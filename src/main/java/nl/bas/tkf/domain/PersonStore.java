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
     * The merge is atomic, so simultaneous posts of the same person cannot overwrite each other.
     *
     * @return the person as it is stored now
     */
    public Person save(Person posted) {
        return peopleById.merge(posted.id(), posted, Person::mergedWith);
    }

    public Optional<Person> find(Long id) {
        return Optional.ofNullable(peopleById.get(id));
    }
}
