package nl.bas.tkf.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class PersonStoreIndexTest {

    private final PersonStore store = new PersonStore(IgnoreList.inMemory());

    @Test
    void knowsWhoListsAPersonAsChildAndWhoNamesAPersonAsPartner() {
        store.save(new Person(1L, null, null, null, null, 2L, List.of(5L, 6L)));
        store.save(new Person(3L, null, null, null, null, null, List.of(5L)));

        assertThat(ids(store.findListingAsChild(5L))).containsExactlyInAnyOrder(1L, 3L);
        assertThat(ids(store.findListingAsChild(6L))).containsExactly(1L);
        assertThat(ids(store.findNamingAsPartner(2L))).containsExactly(1L);
        assertThat(ids(store.findNamingAsPartner(1L))).containsExactly(2L);
    }

    @Test
    void knowsNobodyWhenNobodyListsOrNamesAPerson() {
        store.save(new Person(1L, null, null, null, null, null, List.of(5L)));

        assertThat(store.findListingAsChild(1L)).isEmpty();
        assertThat(store.findListingAsChild(404L)).isEmpty();
        assertThat(store.findNamingAsPartner(404L)).isEmpty();
    }

    @Test
    void forgetsAChildWhoIsNoLongerListedWhenTheListOfChildrenIsReplaced() {
        store.save(new Person(1L, null, null, null, null, null, List.of(5L)));

        store.save(new Person(1L, null, null, null, null, null, List.of(6L)));

        assertThat(store.findListingAsChild(5L)).isEmpty();
        assertThat(ids(store.findListingAsChild(6L))).containsExactly(1L);
    }

    @Test
    void aParentWhoNoLongerListsAChildDoesNotBlockTheChildFromHavingTwoOtherParents() {
        store.save(new Person(1L, null, null, null, null, null, List.of(5L)));
        store.save(new Person(1L, null, null, null, null, null, List.of(6L)));

        Person child = store.save(new Person(5L, null, null, 2L, 3L, null, null)).orElseThrow();

        assertThat(child.parentIds()).containsExactly(2L, 3L);
    }

    @Test
    void listsAPersonOnlyOnceWhenItIsPostedAgain() {
        Person ada = new Person(1L, null, null, null, null, 2L, List.of(5L));

        store.save(ada);
        store.save(ada);

        assertThat(ids(store.findListingAsChild(5L))).containsExactly(1L);
        assertThat(ids(store.findNamingAsPartner(2L))).containsExactly(1L);
    }

    @Test
    void knowsWhoNamesAPersonAsAParent() {
        store.save(new Person(5L, null, null, 2L, 3L, null, null));
        store.save(new Person(6L, null, null, 3L, null, null, null));

        assertThat(ids(store.findNamingAsParent(3L))).containsExactlyInAnyOrder(5L, 6L);
        assertThat(ids(store.findNamingAsParent(2L))).containsExactly(5L);
        assertThat(store.findNamingAsParent(5L)).isEmpty();
    }

    @Test
    void forgetsAParentWhoIsNoLongerNamedWhenTheChildIsDeleted() {
        store.save(new Person(5L, null, null, 2L, 3L, null, null));

        store.delete(List.of(5L));

        assertThat(store.findNamingAsParent(2L)).isEmpty();
        assertThat(store.findNamingAsParent(3L)).isEmpty();
    }

    @Test
    void theIndexesAlwaysMatchWhatAFullScanOfAllPeopleFindsAndNobodyDeletedLeavesATrace() {
        int deletedPeople = 0;
        for (long seed = 1; seed <= 20; seed++) {
            IgnoreList randomIgnoreList = IgnoreList.inMemory();
            PersonStore randomStore = new PersonStore(randomIgnoreList);
            Random random = new Random(seed);
            int accepted = 0;
            int rejected = 0;

            for (int post = 0; post < 2_000; post++) {
                if (random.nextInt(200) == 0) {
                    randomStore.delete(List.of(1L + random.nextInt(40)));
                    deletedPeople++;
                    assertThatTheIndexesMatchAFullScan(randomStore, seed);
                    assertThatNobodyDeletedLeavesATrace(randomStore, randomIgnoreList, seed);
                    continue;
                }
                try {
                    randomStore.save(randomPerson(random));
                    accepted++;
                } catch (IntegrityViolationException e) {
                    rejected++;
                }
            }

            assertThat(accepted).as("accepted posts for seed %d", seed).isPositive();
            assertThat(rejected).as("rejected posts for seed %d", seed).isPositive();
            assertThatTheIndexesMatchAFullScan(randomStore, seed);
            assertThatNobodyDeletedLeavesATrace(randomStore, randomIgnoreList, seed);
        }
        assertThat(deletedPeople).as("deleted people").isGreaterThan(100);
    }

    private static void assertThatTheIndexesMatchAFullScan(PersonStore randomStore, long seed) {
        for (long id = 1; id <= 40; id++) {
            long personId = id;
            assertThat(ids(randomStore.findListingAsChild(id))).as("listing %d, seed %d", id, seed)
                    .containsExactlyInAnyOrderElementsOf(idsOfWhoMatches(randomStore, p -> p.hasChild(personId)));
            assertThat(ids(randomStore.findNamingAsPartner(id))).as("naming as partner %d, seed %d", id, seed)
                    .containsExactlyInAnyOrderElementsOf(idsOfWhoMatches(randomStore, p -> p.hasPartner(personId)));
            assertThat(ids(randomStore.findNamingAsParent(id))).as("naming as parent %d, seed %d", id, seed)
                    .containsExactlyInAnyOrderElementsOf(
                            idsOfWhoMatches(randomStore, p -> p.parentIds().contains(personId)));
        }
    }

    private static Set<Long> idsOfWhoMatches(PersonStore randomStore, Predicate<Person> matches) {
        return randomStore.findAll().filter(matches).map(Person::id).collect(Collectors.toSet());
    }

    /** A deleted person is not stored, and nobody who is stored refers to them. */
    private static void assertThatNobodyDeletedLeavesATrace(
            PersonStore randomStore, IgnoreList randomIgnoreList, long seed) {
        for (long id = 1; id <= 40; id++) {
            if (randomIgnoreList.contains(id)) {
                assertThat(randomStore.find(id)).as("deleted person %d, seed %d", id, seed).isEmpty();
            }
        }
        randomStore.findAll().forEach(person -> assertThat(person.withoutReferencesTo(randomIgnoreList::contains))
                .as("person %d refers to nobody who was deleted, seed %d", person.id(), seed)
                .isSameAs(person));
    }

    /** A random person out of 40 with random relations to the others, so plenty of posts contradict each other. */
    private static Person randomPerson(Random random) {
        long id = 1 + random.nextInt(40);
        Long parent1 = random.nextInt(3) == 0 ? randomOther(random, id) : null;
        Long parent2 = random.nextInt(3) == 0 ? randomOther(random, id) : null;
        Long partner = random.nextInt(3) == 0 ? randomOther(random, id) : null;
        List<Long> children = random.ints(random.nextInt(5), 0, 40).mapToObj(i -> (long) i + 1)
                .filter(child -> child != id).toList();
        return new Person(id, null, null, parent1, parent2, partner, children);
    }

    private static long randomOther(Random random, long id) {
        long other;
        do {
            other = 1 + random.nextInt(40);
        } while (other == id);
        return other;
    }

    private static List<Long> ids(List<Person> people) {
        return people.stream().map(Person::id).toList();
    }
}
