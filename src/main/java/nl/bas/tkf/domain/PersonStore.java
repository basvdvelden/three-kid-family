package nl.bas.tkf.domain;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Keeps every person we have received in memory, by id.
 */
@Component
public class PersonStore {

    private final Map<Long, Person> peopleById = new ConcurrentHashMap<>();

    /**
     * Stores a person, merging it into the person we already know with the same id, if any.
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
        checkPartner(person);
        checkChildren(person);
        checkParents(person);
        peopleById.put(person.id(), person);
        return person;
    }

    public Optional<Person> find(Long id) {
        return Optional.ofNullable(peopleById.get(id));
    }

    /**
     * A partner relation goes both ways: if two people name each other, or one names the other,
     * nobody may name a third person. A partner that is not known (yet) never contradicts anything.
     */
    private void checkPartner(Person person) {
        if (person.partner() == null) {
            return;
        }
        Long partnerId = person.partner().id();

        Optional<Person> partner = find(partnerId);
        if (partner.isPresent() && partner.get().partner() != null && !partner.get().hasPartner(person.id())) {
            throw new IntegrityViolationException("Person %d cannot have partner %d: person %d already has partner %d"
                    .formatted(person.id(), partnerId, partnerId, partner.get().partner().id()));
        }

        for (Person other : peopleById.values()) {
            if (other.hasPartner(person.id()) && !other.id().equals(partnerId)) {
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
        for (PersonReference childReference : person.children()) {
            Set<Long> parentIds = find(childReference.id()).map(Person::parentIds).orElse(Set.of());
            if (parentIds.size() >= 2 && !parentIds.contains(person.id())) {
                throw new IntegrityViolationException("Person %d cannot have child %d: person %d already has parents %s"
                        .formatted(person.id(), childReference.id(), childReference.id(), parentIds));
            }
        }
    }

    /**
     * The other way around: a person with two parents cannot be listed as a child by anyone else.
     * With fewer than two parents there is still room for whoever lists the person as their child.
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
