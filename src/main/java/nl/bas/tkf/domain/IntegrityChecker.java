package nl.bas.tkf.domain;

import java.util.Map;
import java.util.Set;

/**
 * Checks that a person does not contradict the relations of the people we have stored already.
 * A relation that is missing, or that refers to a person we do not know (yet), is never a contradiction.
 */
class IntegrityChecker {

    /**
     * @param person the person as it is about to be stored
     * @param people the people we have stored, by id
     * @throws IntegrityViolationException if the person contradicts a relation of a stored person
     */
    void check(Person person, Map<Long, Person> people) {
        checkPartner(person, people);
        checkChildren(person, people);
        checkParents(person, people);
    }

    /**
     * A partner relation goes both ways: if two people name each other, or one names the other,
     * nobody may name a third person. A partner that is not known (yet) never contradicts anything.
     */
    private void checkPartner(Person person, Map<Long, Person> people) {
        if (person.partnerId() == null) {
            return;
        }
        long partnerId = person.partnerId();

        Person partner = people.get(partnerId);
        if (partner != null && partner.partnerId() != null && !partner.hasPartner(person.id())) {
            throw new IntegrityViolationException("Person %d cannot have partner %d: person %d already has partner %d"
                    .formatted(person.id(), partnerId, partnerId, partner.partnerId()));
        }

        for (Person other : people.values()) {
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
    private void checkChildren(Person person, Map<Long, Person> people) {
        for (long childId : person.childIds()) {
            Person child = people.get(childId);
            Set<Long> parentIds = child == null ? Set.of() : child.parentIds();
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
    private void checkParents(Person person, Map<Long, Person> people) {
        Set<Long> parentIds = person.parentIds();
        if (parentIds.size() < 2) {
            return;
        }
        for (Person other : people.values()) {
            if (other.hasChild(person.id()) && !parentIds.contains(other.id())) {
                throw new IntegrityViolationException("Person %d cannot have parents %s: person %d already lists them as a child"
                        .formatted(person.id(), parentIds, other.id()));
            }
        }
    }
}
