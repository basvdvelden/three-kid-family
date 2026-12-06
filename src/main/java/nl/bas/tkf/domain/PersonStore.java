package nl.bas.tkf.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * Keeps every person we have received in memory, by id, except the people that were deleted.
 *
 * <p>Besides the people themselves it keeps indexes that answer "who lists this person as a child?",
 * "who names this person as their partner?" and "who names this person as a parent?" without going through
 * everybody. They are only changed and read while holding the lock of this store, and every change of a person
 * goes through {@link #put} or {@link #remove} so that they cannot get out of step with the people.
 */
@Component
public class PersonStore {

    private final Map<Long, Person> peopleById = new ConcurrentHashMap<>();
    private final ReferenceIndex listingAsChild = new ReferenceIndex();
    private final ReferenceIndex namingAsPartner = new ReferenceIndex();
    private final ReferenceIndex namingAsParent = new ReferenceIndex();
    private final IntegrityChecker integrityChecker = new IntegrityChecker();
    private final IgnoreList ignoreList;
    private final List<Consumer<Set<Long>>> changeListeners = new ArrayList<>();
    private final Set<Long> idsChanged = new LinkedHashSet<>();

    public PersonStore(IgnoreList ignoreList) {
        this.ignoreList = ignoreList;
    }

    /**
     * Stores a person, merging it into the person we already know with the same id, if any.
     * Every person it refers to is stored as well, as a placeholder if we did not know them yet,
     * and is given a reference back to this person.
     * Checking the person against the stored people and storing it happen as one step,
     * so simultaneous posts can neither lose data nor sneak past the integrity checks.
     * When everything is stored, the change listeners are told which people were stored or changed.
     *
     * <p>A person who was deleted is ignored, and so is every reference to a deleted person: the post
     * is handled as if those references were not in it.
     *
     * @return the person as it is stored now, or empty if the person was deleted before and so is ignored
     * @throws IntegrityViolationException if the person contradicts a relation that is stored already,
     *                                     in which case nothing is stored
     */
    public synchronized Optional<Person> save(Person posted) {
        if (ignoreList.contains(posted.id())) {
            return Optional.empty();
        }
        idsChanged.clear();
        Person postedWithoutIgnored = posted.withoutReferencesTo(ignoreList::contains);
        Person person = find(posted.id())
                .map(known -> known.mergedWith(postedWithoutIgnored))
                .orElse(postedWithoutIgnored);
        person = withParentsWhoListThemAsChild(person);
        integrityChecker.check(person, this);
        put(person);
        referBackToPerson(person);
        tellListeners();
        return Optional.of(person);
    }

    /**
     * Deletes the people with the given ids and remembers the ids forever, see {@link #save}. Everybody who
     * refers to a deleted person loses that reference, as if it was never made. Ids of people we never
     * received are remembered as well. The change listeners are told which people were removed or changed.
     *
     * <p>The ids are written to the ignore list first and outside the lock of this store: that can take a
     * while, and when it fails nothing has changed. Meanwhile saves already ignore the deleted people.
     */
    public void delete(Collection<Long> ids) {
        ignoreList.add(ids);
        removePeople(Set.copyOf(ids));
    }

    private synchronized void removePeople(Set<Long> ids) {
        idsChanged.clear();
        Set<Long> referrerIds = new LinkedHashSet<>();
        for (long id : ids) {
            referrerIds.addAll(listingAsChild.referrerIds(id));
            referrerIds.addAll(namingAsPartner.referrerIds(id));
            referrerIds.addAll(namingAsParent.referrerIds(id));
        }
        ids.forEach(this::remove);
        for (long referrerId : referrerIds) {
            find(referrerId).ifPresent(referrer -> {
                Person withoutDeleted = referrer.withoutReferencesTo(ids::contains);
                if (withoutDeleted != referrer) {
                    put(withoutDeleted);
                }
            });
        }
        tellListeners();
    }

    /**
     * Registers a listener that is told the ids of the people that were stored, changed or removed by a save
     * or delete. It is called while the store is still locked, so it sees exactly the state after that
     * change and no other change can interfere. It must be quick and must not change people itself.
     */
    public synchronized void onChange(Consumer<Set<Long>> listener) {
        changeListeners.add(listener);
    }

    public Optional<Person> find(long id) {
        return Optional.ofNullable(peopleById.get(id));
    }

    /**
     * Everyone we know, including placeholders, in no particular order.
     */
    public Stream<Person> findAll() {
        return peopleById.values().stream();
    }

    /**
     * Everyone who lists the person with this id as a child.
     */
    synchronized List<Person> findListingAsChild(long id) {
        return peopleWithIds(listingAsChild.referrerIds(id));
    }

    /**
     * Everyone who names the person with this id as their partner.
     */
    synchronized List<Person> findNamingAsPartner(long id) {
        return peopleWithIds(namingAsPartner.referrerIds(id));
    }

    /**
     * Everyone who names the person with this id as one of their parents.
     */
    synchronized List<Person> findNamingAsParent(long id) {
        return peopleWithIds(namingAsParent.referrerIds(id));
    }

    private void tellListeners() {
        if (!idsChanged.isEmpty()) {
            changeListeners.forEach(listener -> listener.accept(idsChanged));
        }
    }

    private List<Person> peopleWithIds(Set<Long> ids) {
        return ids.stream().map(peopleById::get).toList();
    }

    /**
     * Posting a person must not lose the parents that were filled in for it because they list it as a child,
     * for instance when the person names only its other parent. They stay parents as long as there is room.
     */
    private Person withParentsWhoListThemAsChild(Person person) {
        Person result = person;
        for (Person other : findListingAsChild(person.id())) {
            result = result.withParentIfRoom(other.id());
        }
        return result;
    }

    /**
     * Gives everyone the person refers to a reference back to the person. The integrity checks
     * have already made sure that this never conflicts with what is stored.
     */
    private void referBackToPerson(Person person) {
        if (person.partnerId() != null) {
            addReference(person.partnerId(), other -> other.withPartnerIfMissing(person.id()));
        }
        for (long parentId : person.parentIds()) {
            addReference(parentId, other -> other.withChild(person.id()));
        }
        for (long childId : person.childIds()) {
            addReference(childId, other -> other.withParentIfRoom(person.id()));
        }
    }

    private void addReference(long id, UnaryOperator<Person> reference) {
        Person other = find(id).orElse(Person.placeholder(id));
        Person updated = reference.apply(other);
        if (updated != other) {
            put(updated);
        }
    }

    /**
     * The only place where a person is stored, so that the indexes always match the people.
     */
    private void put(Person person) {
        Person previous = peopleById.put(person.id(), person);
        if (previous != null) {
            removeFromIndexes(previous);
        }
        addToIndexes(person);
        idsChanged.add(person.id());
    }

    private void remove(long id) {
        Person removed = peopleById.remove(id);
        if (removed != null) {
            removeFromIndexes(removed);
            idsChanged.add(id);
        }
    }

    private void addToIndexes(Person person) {
        for (long childId : person.childIds()) {
            listingAsChild.add(childId, person.id());
        }
        if (person.partnerId() != null) {
            namingAsPartner.add(person.partnerId(), person.id());
        }
        for (long parentId : person.parentIds()) {
            namingAsParent.add(parentId, person.id());
        }
    }

    private void removeFromIndexes(Person person) {
        for (long childId : person.childIds()) {
            listingAsChild.remove(childId, person.id());
        }
        if (person.partnerId() != null) {
            namingAsPartner.remove(person.partnerId(), person.id());
        }
        for (long parentId : person.parentIds()) {
            namingAsParent.remove(parentId, person.id());
        }
    }
}
