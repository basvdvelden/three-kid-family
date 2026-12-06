package nl.bas.tkf.domain;

import java.util.Map;
import java.util.Optional;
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
}
