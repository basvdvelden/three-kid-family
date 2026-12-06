package nl.bas.tkf.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class PersonStorePlaceholderTest {

    private final PersonStore store = new PersonStore(IgnoreList.inMemory());

    @Test
    void storesAPlaceholderForEveryPersonThatIsReferredTo() {
        store.save(new Person(10L, "Ada", null, 1L, 2L, 3L, List.of(4L, 5L)));

        for (long id : List.of(1L, 2L, 3L, 4L, 5L)) {
            assertThat(store.find(id)).as("person %d", id).isPresent();
            assertThat(store.find(id).orElseThrow().name()).as("name of person %d", id).isNull();
        }
    }

    @Test
    void placeholdersReferBackToThePerson() {
        store.save(new Person(10L, "Ada", null, 1L, 2L, 3L, List.of(4L, 5L)));

        assertThat(store.find(1L).orElseThrow().childIds()).containsExactly(10L);
        assertThat(store.find(2L).orElseThrow().childIds()).containsExactly(10L);
        assertThat(store.find(3L).orElseThrow().partnerId()).isEqualTo(10L);
        assertThat(store.find(4L).orElseThrow().parentIds()).containsExactly(10L);
        assertThat(store.find(5L).orElseThrow().parentIds()).containsExactly(10L);
    }

    @Test
    void aPersonReferredToMoreThanOnceIsReferredBackToOnlyOnce() {
        Person ada = new Person(10L, "Ada", null, null, null, 3L, List.of(4L));

        store.save(ada);
        store.save(ada);

        assertThat(store.find(3L).orElseThrow().partnerId()).isEqualTo(10L);
        assertThat(store.find(4L).orElseThrow().parentIds()).containsExactly(10L);
    }

    @Test
    void postingAPlaceholderItselfFillsItInAndKeepsWhatWasFilledInForIt() {
        store.save(new Person(10L, "Ada", null, null, null, null, List.of(4L)));

        Person child = store.save(new Person(4L, "Byron", LocalDate.of(1836, 5, 12), null, null, null, null))
                .orElseThrow();

        assertThat(child.name()).isEqualTo("Byron");
        assertThat(child.birthDate()).isEqualTo(LocalDate.of(1836, 5, 12));
        assertThat(child.parentIds()).containsExactly(10L);
    }

    @Test
    void aSecondParentIsFilledInNextToTheFirst() {
        store.save(new Person(10L, null, null, null, null, null, List.of(4L)));

        store.save(new Person(11L, null, null, null, null, null, List.of(4L)));

        assertThat(store.find(4L).orElseThrow().parentIds()).containsExactly(10L, 11L);
    }

    @Test
    void aPersonWeAlreadyKnowIsReferredToToo() {
        store.save(new Person(4L, "Byron", null, 1L, null, null, null));

        store.save(new Person(10L, "Ada", null, null, null, null, List.of(4L)));

        Person child = store.find(4L).orElseThrow();
        assertThat(child.name()).isEqualTo("Byron");
        assertThat(child.parentIds()).containsExactly(1L, 10L);
    }

    @Test
    void aPostedChildKeepsTheParentWhoListsItWhenItNamesOnlyItsOtherParent() {
        store.save(new Person(10L, null, null, null, null, null, List.of(4L)));

        Person child = store.save(new Person(4L, "Byron", null, 11L, null, null, null)).orElseThrow();

        assertThat(child.parentIds()).containsExactlyInAnyOrder(10L, 11L);
    }

    @Test
    void aPostedChildKeepsTheParentWhoListsItWhenItNamesThatParentAgain() {
        store.save(new Person(10L, null, null, null, null, null, List.of(4L)));

        Person child = store.save(new Person(4L, "Byron", null, 10L, 11L, null, null)).orElseThrow();

        assertThat(child.parentIds()).containsExactlyInAnyOrder(10L, 11L);
    }

    @Test
    void aRejectedPersonLeavesNoPlaceholdersBehind() {
        store.save(new Person(2L, null, null, null, null, 3L, null));

        assertThatThrownBy(() -> store.save(new Person(1L, null, null, null, null, 2L, List.of(9L))))
                .isInstanceOf(IntegrityViolationException.class);

        assertThat(store.find(1L)).isEmpty();
        assertThat(store.find(9L)).isEmpty();
    }
}
