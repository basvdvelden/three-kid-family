package nl.bas.tkf.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class ThreeKidFamilyFinderTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 7);
    private static final LocalDate A_CHILD = TODAY.minusYears(6);
    private static final LocalDate AN_ADULT = TODAY.minusYears(30);

    private final PersonStore store = new PersonStore(IgnoreList.inMemory());
    private final ThreeKidFamilyFinder finder = new ThreeKidFamilyFinder(
            store, Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC));

    @Test
    void findsNobodyWhenNobodyIsStored() {
        assertThat(finder.findMatchingPeople()).isEmpty();
    }

    @Test
    void findsBothPartnersOfAFamilyWithThreeChildrenOfWhomOneIsUnder18() {
        postPartners(1L, 2L, 11L, 12L, 13L);
        postChild(11L, A_CHILD, 1L, 2L);
        postChild(12L, AN_ADULT, 1L, 2L);
        postChild(13L, AN_ADULT, 1L, 2L);

        assertThat(finder.findMatchingPeople()).extracting(Person::id).containsExactly(1L, 2L);
    }

    @Test
    void findsEverythingWeKnowAboutTheMatchingPeople() {
        store.save(new Person(1L, "Ada", AN_ADULT, null, null, 2L, List.of(11L, 12L, 13L)));
        postChild(11L, A_CHILD, 1L, 2L);
        postChild(12L, AN_ADULT, 1L, 2L);
        postChild(13L, AN_ADULT, 1L, 2L);

        Person ada = finder.findMatchingPeople().getFirst();

        assertThat(ada).isEqualTo(new Person(1L, "Ada", AN_ADULT, null, null, 2L, List.of(11L, 12L, 13L)));
    }

    @Test
    void findsOnlyThePartnerWhoHasExactlyThreeChildren() {
        postPartners(1L, 2L, 11L, 12L, 13L);
        postChild(11L, A_CHILD, 1L, 2L);
        postChild(12L, AN_ADULT, 1L, 2L);
        postChild(13L, AN_ADULT, 1L, 2L);
        postChild(14L, AN_ADULT, 2L, null);

        assertThat(finder.findMatchingPeople()).extracting(Person::id).containsExactly(1L);
    }

    @Test
    void findsNobodyWithoutAPartner() {
        store.save(new Person(1L, null, null, null, null, null, List.of(11L, 12L, 13L)));
        postChild(11L, A_CHILD, 1L, 2L);
        postChild(12L, AN_ADULT, 1L, 2L);
        postChild(13L, AN_ADULT, 1L, 2L);

        assertThat(finder.findMatchingPeople()).isEmpty();
    }

    @Test
    void findsNobodyWithTwoChildren() {
        postPartners(1L, 2L, 11L, 12L);
        postChild(11L, A_CHILD, 1L, 2L);
        postChild(12L, A_CHILD, 1L, 2L);

        assertThat(finder.findMatchingPeople()).isEmpty();
    }

    @Test
    void findsNobodyWithFourChildren() {
        postPartners(1L, 2L, 11L, 12L, 13L, 14L);
        postChild(11L, A_CHILD, 1L, 2L);
        postChild(12L, A_CHILD, 1L, 2L);
        postChild(13L, A_CHILD, 1L, 2L);
        postChild(14L, A_CHILD, 1L, 2L);

        assertThat(finder.findMatchingPeople()).isEmpty();
    }

    @Test
    void findsNobodyWhenAChildDoesNotHaveThePartnerAsParent() {
        postChild(11L, A_CHILD, 1L, 2L);
        postChild(12L, A_CHILD, 1L, 2L);
        postChild(13L, A_CHILD, 99L, null);
        store.save(new Person(1L, null, null, null, null, 2L, List.of(11L, 12L, 13L)));

        assertThat(store.find(13L).orElseThrow().parentIds()).containsExactly(99L, 1L);
        assertThat(finder.findMatchingPeople()).isEmpty();
    }

    @Test
    void findsNobodyWhenAllChildrenAreAdults() {
        postPartners(1L, 2L, 11L, 12L, 13L);
        postChild(11L, AN_ADULT, 1L, 2L);
        postChild(12L, AN_ADULT, 1L, 2L);
        postChild(13L, TODAY.minusYears(18), 1L, 2L);

        assertThat(finder.findMatchingPeople()).isEmpty();
    }

    @Test
    void findsNobodyWhileNoBirthDateIsKnown() {
        postPartners(1L, 2L, 11L, 12L, 13L);

        assertThat(finder.findMatchingPeople()).isEmpty();
    }

    @Test
    void findsTheFamilyAsSoonAsTheBirthDateOfAChildUnder18ArrivesAndNotAfterItChangesToAnAdult() {
        postPartners(1L, 2L, 11L, 12L, 13L);
        assertThat(finder.findMatchingPeople()).isEmpty();

        postChild(11L, A_CHILD, 1L, 2L);
        assertThat(finder.findMatchingPeople()).extracting(Person::id).containsExactly(1L, 2L);

        postChild(11L, AN_ADULT, null, null);
        assertThat(finder.findMatchingPeople()).isEmpty();
    }

    @Test
    void stopsFindingAFamilyWhenTheYoungestChildTurns18OvernightWithoutAnyNewPost() {
        SettableClock clock = new SettableClock(TODAY);
        PersonStore ownStore = new PersonStore(IgnoreList.inMemory());
        ThreeKidFamilyFinder ownFinder = new ThreeKidFamilyFinder(ownStore, clock);
        postFamilyWithAChildWhoTurns18Tomorrow(ownStore);
        assertThat(ownFinder.findMatchingPeople()).extracting(Person::id).containsExactly(1L, 2L);

        clock.setDay(TODAY.plusDays(1));

        assertThat(ownFinder.findMatchingPeople()).isEmpty();
    }

    @Test
    void stopsFindingAFamilyWhenTheYoungestChildTurns18OvernightAndTheNextPostComesIn() {
        SettableClock clock = new SettableClock(TODAY);
        PersonStore ownStore = new PersonStore(IgnoreList.inMemory());
        ThreeKidFamilyFinder ownFinder = new ThreeKidFamilyFinder(ownStore, clock);
        postFamilyWithAChildWhoTurns18Tomorrow(ownStore);
        clock.setDay(TODAY.plusDays(1));

        ownStore.save(Person.placeholder(500L));

        assertThat(ownFinder.findMatchingPeople()).isEmpty();
    }

    @Test
    void findsAFamilyThatWasStoredBeforeTheFinderWasCreated() {
        PersonStore ownStore = new PersonStore(IgnoreList.inMemory());
        postFamilyWithAChildWhoTurns18Tomorrow(ownStore);

        ThreeKidFamilyFinder lateFinder = new ThreeKidFamilyFinder(ownStore, Clock.fixed(
                TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC));

        assertThat(lateFinder.findMatchingPeople()).extracting(Person::id).containsExactly(1L, 2L);
    }

    @Test
    void neverShowsHalfOfWhatOneSaveChangesToWhoMatches() throws InterruptedException {
        postPartners(1L, 2L, 11L, 12L, 13L);
        postChild(11L, AN_ADULT, 1L, 2L);
        postChild(12L, AN_ADULT, 1L, 2L);
        postChild(13L, AN_ADULT, 1L, 2L);
        AtomicBoolean saving = new AtomicBoolean(true);
        AtomicReference<List<Long>> halfOfTheFamily = new AtomicReference<>();
        Thread reader = new Thread(() -> {
            while (saving.get()) {
                List<Long> ids = finder.findMatchingPeople().stream().map(Person::id).toList();
                if (ids.size() == 1) {
                    halfOfTheFamily.compareAndSet(null, ids);
                }
            }
        });
        reader.start();

        for (int i = 0; i < 20_000; i++) {
            postChild(11L, A_CHILD, null, null); // both partners start to match in this one save
            postChild(11L, AN_ADULT, null, null); // and both stop in this one
        }
        saving.set(false);
        reader.join();

        assertThat(halfOfTheFamily.get()).as("the ids that were found while the other partner was missing").isNull();
    }

    @Test
    void alwaysFindsWhatAFullScanOfAllPeopleFinds() {
        int comparisons = 0;
        int comparisonsWithMatches = 0;
        for (long seed = 1; seed <= 30; seed++) {
            PersonStore randomStore = new PersonStore(IgnoreList.inMemory());
            ThreeKidFamilyFinder randomFinder = new ThreeKidFamilyFinder(randomStore, Clock.fixed(
                    TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
            Random random = new Random(seed);

            for (int post = 0; post < 400; post++) {
                try {
                    randomStore.save(randomPerson(random));
                } catch (IntegrityViolationException e) {
                    continue;
                }
                List<Person> expected = findByFullScan(randomStore);
                assertThat(randomFinder.findMatchingPeople())
                        .as("after post %d with seed %d", post, seed)
                        .isEqualTo(expected);
                comparisons++;
                if (!expected.isEmpty()) {
                    comparisonsWithMatches++;
                }
            }
        }

        assertThat(comparisons).isPositive();
        assertThat(comparisonsWithMatches).as("comparisons in which somebody matched").isGreaterThan(100);
    }

    /** The pattern worked out the slow and obvious way, from everybody we know. */
    private static List<Person> findByFullScan(PersonStore fullStore) {
        return fullStore.findAll()
                .filter(person -> person.partnerId() != null && person.childIds().size() == 3)
                .filter(person -> person.childIds().stream().allMatch(childId ->
                        fullStore.find(childId).orElseThrow().parentIds().contains(person.partnerId())))
                .filter(person -> person.childIds().stream().anyMatch(childId ->
                        fullStore.find(childId).orElseThrow().isUnder18(TODAY)))
                .sorted(Comparator.comparingLong(Person::id))
                .toList();
    }

    /**
     * Posts parts of three families (two parents and three children each) in random order, sometimes incomplete
     * or with a fourth child, with birth dates around the 18th birthday, mixed with fully random people.
     * That makes families come and go as a family match.
     */
    private static Person randomPerson(Random random) {
        long base = 10L * random.nextInt(3);
        long parent1 = base + 1;
        long parent2 = base + 2;
        List<Long> children = List.of(base + 3, base + 4, base + 5);
        int kind = random.nextInt(10);
        if (kind < 3) {
            return new Person(parent1, null, null, null, null, parent2, someOf(children, random));
        }
        if (kind < 6) {
            return new Person(parent2, null, null, null, null, parent1, someOf(children, random));
        }
        if (kind < 9) {
            long child = children.get(random.nextInt(3));
            LocalDate birthDate = TODAY.minusYears(15).minusDays(random.nextInt(365 * 6));
            return switch (random.nextInt(4)) {
                case 0 -> new Person(child, null, birthDate, parent1, null, null, null);
                case 1 -> new Person(child, null, birthDate, null, parent2, null, null);
                default -> new Person(child, null, birthDate, parent1, parent2, null, null);
            };
        }
        long id = 1 + random.nextInt(30);
        Long partner = random.nextBoolean() ? randomOther(random, id) : null;
        Long parent = random.nextBoolean() ? randomOther(random, id) : null;
        return new Person(id, null, null, parent, null, partner, List.of(randomOther(random, id)));
    }

    /** Usually all three children, sometimes only two, sometimes a fourth one as well. */
    private static List<Long> someOf(List<Long> children, Random random) {
        return switch (random.nextInt(6)) {
            case 0 -> children.subList(0, 2);
            case 1 -> List.of(children.get(0), children.get(1), children.get(2), children.get(0) + 5);
            default -> children;
        };
    }

    private static long randomOther(Random random, long id) {
        long other;
        do {
            other = 1 + random.nextInt(30);
        } while (other == id);
        return other;
    }

    private static void postFamilyWithAChildWhoTurns18Tomorrow(PersonStore target) {
        target.save(new Person(1L, null, null, null, null, 2L, List.of(11L, 12L, 13L)));
        target.save(new Person(2L, null, null, null, null, 1L, List.of(11L, 12L, 13L)));
        target.save(new Person(11L, null, TODAY.minusYears(18).plusDays(1), 1L, 2L, null, null));
        target.save(new Person(12L, null, AN_ADULT, 1L, 2L, null, null));
        target.save(new Person(13L, null, AN_ADULT, 1L, 2L, null, null));
    }

    /** A clock that tells a day that the test can change. */
    private static class SettableClock extends Clock {
        private Instant instant;

        SettableClock(LocalDate day) {
            setDay(day);
        }

        void setDay(LocalDate day) {
            instant = day.atStartOfDay().toInstant(ZoneOffset.UTC);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    /** Both partners name each other and the same three children. */
    private void postPartners(long id, long partnerId, long... childIds) {
        List<Long> children = Arrays.stream(childIds).boxed().toList();
        store.save(new Person(id, null, null, null, null, partnerId, children));
        store.save(new Person(partnerId, null, null, null, null, id, children));
    }

    private void postChild(long id, LocalDate birthDate, Long parent1Id, Long parent2Id) {
        store.save(new Person(id, null, birthDate, parent1Id, parent2Id, null, null));
    }
}
