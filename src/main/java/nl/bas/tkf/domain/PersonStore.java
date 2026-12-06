package nl.bas.tkf.domain;

import java.util.Map;
import java.util.Optional;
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
    private final IntegrityChecker integrityChecker = new IntegrityChecker();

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
        integrityChecker.check(person, peopleById);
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
}
