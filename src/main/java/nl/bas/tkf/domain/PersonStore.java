package nl.bas.tkf.domain;

import java.util.ArrayList;
import java.util.HashMap;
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
 * Keeps every person we have received in memory, by id.
 *
 * <p>Besides the people themselves it keeps two indexes that answer "who lists this person as a child?"
 * and "who names this person as their partner?" without going through everybody. They are only changed
 * and read while holding the lock of this store, and every change of a person goes through {@link #put}
 * so that they cannot get out of step with the people.
 */
@Component
public class PersonStore {

    private final Map<Long, Person> peopleById = new ConcurrentHashMap<>();
    private final Map<Long, Set<Long>> idsListingAsChild = new HashMap<>();
    private final Map<Long, Set<Long>> idsNamingAsPartner = new HashMap<>();
    private final IntegrityChecker integrityChecker = new IntegrityChecker();
    private final List<Consumer<Set<Long>>> changeListeners = new ArrayList<>();
    private final Set<Long> idsChangedBySave = new LinkedHashSet<>();

    /**
     * Stores a person, merging it into the person we already know with the same id, if any.
     * Every person it refers to is stored as well, as a placeholder if we did not know them yet,
     * and is given a reference back to this person.
     * Checking the person against the stored people and storing it happen as one step,
     * so simultaneous posts can neither lose data nor sneak past the integrity checks.
     * When everything is stored, the change listeners are told which people were stored or changed.
     *
     * @return the person as it is stored now
     * @throws IntegrityViolationException if the person contradicts a relation that is stored already,
     *                                     in which case nothing is stored
     */
    public synchronized Person save(Person posted) {
        idsChangedBySave.clear();
        Person person = find(posted.id())
                .map(known -> known.mergedWith(posted))
                .orElse(posted);
        person = withParentsWhoListThemAsChild(person);
        integrityChecker.check(person, this);
        put(person);
        referBackToPerson(person);
        changeListeners.forEach(listener -> listener.accept(idsChangedBySave));
        return person;
    }

    /**
     * Registers a listener that is told the ids of the people that were stored or changed by a save.
     * It is called while the store is still locked, so it sees exactly the state after that save
     * and no other save can interfere. It must be quick and must not save people itself.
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
        return peopleWithIds(idsListingAsChild.get(id));
    }

    /**
     * Everyone who names the person with this id as their partner.
     */
    synchronized List<Person> findNamingAsPartner(long id) {
        return peopleWithIds(idsNamingAsPartner.get(id));
    }

    private List<Person> peopleWithIds(Set<Long> ids) {
        if (ids == null) {
            return List.of();
        }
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
        idsChangedBySave.add(person.id());
    }

    private void addToIndexes(Person person) {
        for (long childId : person.childIds()) {
            idsListingAsChild.computeIfAbsent(childId, id -> new LinkedHashSet<>()).add(person.id());
        }
        if (person.partnerId() != null) {
            idsNamingAsPartner.computeIfAbsent(person.partnerId(), id -> new LinkedHashSet<>()).add(person.id());
        }
    }

    private void removeFromIndexes(Person person) {
        for (long childId : person.childIds()) {
            removeFromIndex(idsListingAsChild, childId, person.id());
        }
        if (person.partnerId() != null) {
            removeFromIndex(idsNamingAsPartner, person.partnerId(), person.id());
        }
    }

    private static void removeFromIndex(Map<Long, Set<Long>> index, long key, long personId) {
        Set<Long> ids = index.get(key);
        ids.remove(personId);
        if (ids.isEmpty()) {
            index.remove(key);
        }
    }
}
