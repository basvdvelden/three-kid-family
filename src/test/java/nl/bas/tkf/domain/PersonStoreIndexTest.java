package nl.bas.tkf.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class PersonStoreIndexTest {

    private final PersonStore store = new PersonStore();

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

        Person child = store.save(new Person(5L, null, null, 2L, 3L, null, null));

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
    void theIndexesAlwaysMatchWhatAFullScanOfAllPeopleFinds() {
        for (long seed = 1; seed <= 20; seed++) {
            PersonStore randomStore = new PersonStore();
            Random random = new Random(seed);
            int accepted = 0;
            int rejected = 0;

            for (int post = 0; post < 2_000; post++) {
                try {
                    randomStore.save(randomPerson(random));
                    accepted++;
                } catch (IntegrityViolationException e) {
                    rejected++;
                }
            }

            assertThat(accepted).as("accepted posts for seed %d", seed).isPositive();
            assertThat(rejected).as("rejected posts for seed %d", seed).isPositive();
            for (long id = 1; id <= 40; id++) {
                long personId = id;
                Set<Long> listing = randomStore.findAll().filter(p -> p.hasChild(personId)).map(Person::id)
                        .collect(Collectors.toSet());
                Set<Long> naming = randomStore.findAll().filter(p -> p.hasPartner(personId)).map(Person::id)
                        .collect(Collectors.toSet());
                assertThat(ids(randomStore.findListingAsChild(id))).as("listing %d, seed %d", id, seed)
                        .containsExactlyInAnyOrderElementsOf(listing);
                assertThat(ids(randomStore.findNamingAsPartner(id))).as("naming %d, seed %d", id, seed)
                        .containsExactlyInAnyOrderElementsOf(naming);
            }
        }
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
