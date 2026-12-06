package nl.bas.tkf.domain;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentSkipListMap;
import org.springframework.stereotype.Component;

/**
 * Finds the people who match the pattern of the challenge: they have a partner and exactly three children
 * who all have that partner as a parent, and at least one of these children is under 18.
 *
 * <p>The people who match are kept up to date instead of worked out again for every question. Whether a person
 * matches only depends on the person, on their children, and on what we know about those children, so after a
 * save only the people who changed and the people who list them as a child have to be checked again.
 * Whether a child is under 18 also changes when a day passes, so on a new day everyone is checked again.
 */
@Component
public class ThreeKidFamilyFinder {

    private static final int CHILD_COUNT = 3;

    private final PersonStore store;
    private final Clock clock;

    /** The people who match, by id. Only changed while holding the lock of this finder. */
    private volatile ConcurrentSkipListMap<Long, Person> matchingPeople = new ConcurrentSkipListMap<>();

    /** The day that {@link #matchingPeople} was worked out for, or null if that has not happened yet. */
    private volatile LocalDate matchingPeopleDay;

    public ThreeKidFamilyFinder(PersonStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
        store.onChange(this::recheckAfterSave);
    }

    /**
     * @return everyone who matches right now, ordered by id; empty if nobody does
     */
    public List<Person> findMatchingPeople() {
        LocalDate today = LocalDate.now(clock);
        if (!today.equals(matchingPeopleDay)) {
            recheckEveryone(today);
        }
        return List.copyOf(matchingPeople.values());
    }

    /**
     * Called by the store while it is locked, after a save changed the people with the given ids.
     */
    private synchronized void recheckAfterSave(Set<Long> changedIds) {
        LocalDate today = LocalDate.now(clock);
        if (!today.equals(matchingPeopleDay)) {
            recheckEveryone(today);
            return;
        }
        for (long id : changedIds) {
            recheck(id, today);
            for (Person parent : store.findListingAsChild(id)) {
                recheck(parent.id(), today);
            }
        }
    }

    private synchronized void recheckEveryone(LocalDate today) {
        if (today.equals(matchingPeopleDay)) {
            return;
        }
        ConcurrentSkipListMap<Long, Person> everyoneWhoMatches = new ConcurrentSkipListMap<>();
        store.findAll()
                .filter(person -> matches(person, today))
                .forEach(person -> everyoneWhoMatches.put(person.id(), person));
        matchingPeople = everyoneWhoMatches;
        matchingPeopleDay = today;
    }

    private void recheck(long id, LocalDate today) {
        Optional<Person> person = store.find(id).filter(found -> matches(found, today));
        if (person.isPresent()) {
            matchingPeople.put(id, person.get());
        } else {
            matchingPeople.remove(id);
        }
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
