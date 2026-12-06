package nl.bas.tkf.domain;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Finds the people who match the pattern of the challenge: they have a partner and exactly three children
 * who all have that partner as a parent, and at least one of these children is under 18.
 */
@Component
public class ThreeKidFamilyFinder {

    private static final int CHILD_COUNT = 3;

    private final PersonStore store;
    private final Clock clock;

    public ThreeKidFamilyFinder(PersonStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    /**
     * @return everyone who matches right now, ordered by id; empty if nobody does
     */
    public List<Person> findMatchingPeople() {
        LocalDate today = LocalDate.now(clock);
        return store.findAll()
                .filter(person -> matches(person, today))
                .sorted(Comparator.comparingLong(Person::id))
                .toList();
    }

    private boolean matches(Person person, LocalDate today) {
        if (person.partnerId() == null || person.childIds().size() != CHILD_COUNT) {
            return false;
        }
        List<Person> children = person.childIds().stream()
                .map(store::find)
                .flatMap(Optional::stream)
                .toList();
        return children.size() == CHILD_COUNT
                && children.stream().allMatch(child -> child.parentIds().contains(person.partnerId()))
                && children.stream().anyMatch(child -> child.isUnder18(today));
    }
}
