package nl.bas.tkf.domain;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.stereotype.Component;

/**
 * Finds the people who match the pattern of the challenge: they have a partner and exactly three children
 * who all have that partner as a parent, and at least one of these children is under 18.
 *
 * <p>The people who match are kept up to date instead of worked out again for every question. Whether a person
 * matches only depends on the person, on their children, and on what we know about those children, so after a
 * save or delete only the people who changed and the people who list them as a child have to be checked again.
 * Whether a child is under 18 also changes when a day passes, so on a new day everyone is checked again.
 *
 * <p>Whoever asks gets an immutable snapshot that is published in one step after a save, so nobody can see
 * half of the effect of a save. Locks are always taken in the order store, then finder: a save holds the lock
 * of the store when it calls {@link #recheckAfterChange}. So while holding the lock of this finder, only read
 * the store with the methods that do not lock ({@code find} and {@code findAll}).
 */
@Component
public class ThreeKidFamilyFinder {

    private static final int CHILD_COUNT = 3;

    private final PersonStore store;
    private final Clock clock;

    /** The people who match, by id. Only changed while holding the lock of this finder. */
    private final TreeMap<Long, Person> matchingPeople = new TreeMap<>();

    /** What was last published, starting with nothing worked out yet. */
    private volatile Matches published = new Matches(null, List.of());

    /** The people who matched on a day, ordered by id. */
    private record Matches(LocalDate day, List<Person> people) {
    }

    public ThreeKidFamilyFinder(PersonStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
        store.onChange(this::recheckAfterChange);
    }

    /**
     * @return everyone who matches right now, ordered by id; empty if nobody does
     */
    public List<Person> findMatchingPeople() {
        LocalDate today = LocalDate.now(clock);
        Matches matches = published;
        if (!today.equals(matches.day())) {
            matches = recheckEveryone(today);
        }
        return matches.people();
    }

    /**
     * Called by the store while it is locked, after a save or delete changed the people with the given ids.
     * That includes the people who were removed.
     */
    private synchronized void recheckAfterChange(Set<Long> changedIds) {
        LocalDate today = LocalDate.now(clock);
        if (!today.equals(published.day())) {
            recheckEveryone(today);
            return;
        }
        boolean changed = false;
        for (long id : changedIds) {
            changed |= recheck(id, today);
            for (Person parent : store.findListingAsChild(id)) {
                changed |= recheck(parent.id(), today);
            }
        }
        if (changed) {
            publish(today);
        }
    }

    private synchronized Matches recheckEveryone(LocalDate today) {
        if (today.equals(published.day())) {
            return published;
        }
        matchingPeople.clear();
        store.findAll()
                .filter(person -> matches(person, today))
                .forEach(person -> matchingPeople.put(person.id(), person));
        return publish(today);
    }

    private Matches publish(LocalDate today) {
        published = new Matches(today, List.copyOf(matchingPeople.values()));
        return published;
    }

    /**
     * @return whether the people who match changed: somebody started or stopped matching, or a person who
     *         matches is different now
     */
    private boolean recheck(long id, LocalDate today) {
        Optional<Person> person = store.find(id).filter(found -> matches(found, today));
        if (person.isPresent()) {
            return !person.get().equals(matchingPeople.put(id, person.get()));
        }
        return matchingPeople.remove(id) != null;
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
