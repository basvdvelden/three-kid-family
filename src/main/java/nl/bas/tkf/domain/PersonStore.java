package nl.bas.tkf.domain;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * Keeps every person we have received in memory, by id.
 */
@Component
public class PersonStore {

    private final Map<Long, Person> peopleById = new ConcurrentHashMap<>();

    /**
     * Stores a person, merging it into the person we already know with the same id, if any.
     * Every person it refers to is stored as well, as a placeholder if we did not know them yet,
     * and is given a reference back to this person.
     * Checking the person against the stored people and storing it happen as one step,
     * so simultaneous posts can neither lose data nor sneak past the integrity checks.
     *
     * @return the person as it is stored now
     * @throws IntegrityViolationException if the person contradicts a relation that is stored already,
     *                                     in which case nothing is stored
     */
    public synchronized Person save(Person posted) {
        Person person = find(posted.id())
                .map(known -> known.mergedWith(posted))
                .orElse(posted);
        person = withParentsWhoListThemAsChild(person);
        checkPartner(person);
        checkChildren(person);
        checkParents(person);
        peopleById.put(person.id(), person);
        referBackToPerson(person);
        return person;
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
     * Posting a person must not lose the parents that were filled in for it because they list it as a child,
     * for instance when the person names only its other parent. They stay parents as long as there is room.
     */
    private Person withParentsWhoListThemAsChild(Person person) {
        Person result = person;
        for (Person other : peopleById.values()) {
            if (other.hasChild(person.id())) {
                result = result.withParentIfRoom(other.id());
            }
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
        peopleById.put(id, reference.apply(other));
    }

    /**
     * A partner relation goes both ways: if two people name each other, or one names the other,
     * nobody may name a third person. A partner that is not known (yet) never contradicts anything.
     */
    private void checkPartner(Person person) {
        if (person.partnerId() == null) {
            return;
        }
        long partnerId = person.partnerId();

        Optional<Person> partner = find(partnerId);
        if (partner.isPresent() && partner.get().partnerId() != null && !partner.get().hasPartner(person.id())) {
            throw new IntegrityViolationException("Person %d cannot have partner %d: person %d already has partner %d"
                    .formatted(person.id(), partnerId, partnerId, partner.get().partnerId()));
        }

        for (Person other : peopleById.values()) {
            if (other.hasPartner(person.id()) && other.id() != partnerId) {
                throw new IntegrityViolationException("Person %d cannot have partner %d: person %d already has partner %d"
                        .formatted(person.id(), partnerId, other.id(), person.id()));
            }
        }
    }

    /**
     * A child has at most two parents, so a stored child that already has two other parents
     * cannot be listed as a child as well. A child with fewer parents, or not known yet, is fine:
     * that is a missing relation, not a contradiction.
     */
    private void checkChildren(Person person) {
        for (long childId : person.childIds()) {
            Set<Long> parentIds = find(childId).map(Person::parentIds).orElse(Set.of());
            if (parentIds.size() >= 2 && !parentIds.contains(person.id())) {
                throw new IntegrityViolationException("Person %d cannot have child %d: person %d already has parents %s"
                        .formatted(person.id(), childId, childId, parentIds));
            }
        }
    }

    /**
     * The other way around: a person with two parents cannot be listed as a child by anyone else.
     * With fewer than two parents, whoever lists the person as a child has been added as a parent already.
     */
    private void checkParents(Person person) {
        Set<Long> parentIds = person.parentIds();
        if (parentIds.size() < 2) {
            return;
        }
        for (Person other : peopleById.values()) {
            if (other.hasChild(person.id()) && !parentIds.contains(other.id())) {
                throw new IntegrityViolationException("Person %d cannot have parents %s: person %d already lists them as a child"
                        .formatted(person.id(), parentIds, other.id()));
            }
        }
    }
}
