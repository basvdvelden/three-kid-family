package nl.bas.tkf.domain;

import java.util.Optional;
import java.util.Set;

/**
 * Checks that a person does not contradict the relations of the people we have stored already.
 * A relation that is missing, or that refers to a person we do not know (yet), is never a contradiction.
 */
class IntegrityChecker {

    /**
     * @param person the person as it is about to be stored
     * @param store  the people we have stored
     * @throws IntegrityViolationException if the person contradicts a relation of a stored person
     */
    void check(Person person, PersonStore store) {
        checkPartner(person, store);
        checkChildren(person, store);
        checkParents(person, store);
    }

    /**
     * A partner relation goes both ways: if two people name each other, or one names the other,
     * nobody may name a third person. A partner that is not known (yet) never contradicts anything.
     */
    private void checkPartner(Person person, PersonStore store) {
        if (person.partnerId() == null) {
            return;
        }
        long partnerId = person.partnerId();

        Optional<Person> partner = store.find(partnerId);
        if (partner.isPresent() && partner.get().partnerId() != null && !partner.get().hasPartner(person.id())) {
            throw new IntegrityViolationException("Person %d cannot have partner %d: person %d already has partner %d"
                    .formatted(person.id(), partnerId, partnerId, partner.get().partnerId()));
        }

        for (Person other : store.findNamingAsPartner(person.id())) {
            if (other.id() != partnerId) {
                throw new IntegrityViolationException(
                        "Person %d cannot have partner %d: person %d already has partner %d"
                                .formatted(person.id(), partnerId, other.id(), person.id()));
            }
        }
    }

    /**
     * A child has at most two parents, so a stored child that already has two other parents
     * cannot be listed as a child as well. A child with fewer parents, or not known yet, is fine:
     * that is a missing relation, not a contradiction.
     */
    private void checkChildren(Person person, PersonStore store) {
        for (long childId : person.childIds()) {
            Set<Long> parentIds = store.find(childId).map(Person::parentIds).orElse(Set.of());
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
    private void checkParents(Person person, PersonStore store) {
        Set<Long> parentIds = person.parentIds();
        if (parentIds.size() < 2) {
            return;
        }
        for (Person other : store.findListingAsChild(person.id())) {
            if (!parentIds.contains(other.id())) {
                throw new IntegrityViolationException(
                        "Person %d cannot have parents %s: person %d already lists them as a child"
                                .formatted(person.id(), parentIds, other.id()));
            }
        }
    }
}
