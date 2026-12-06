package nl.bas.tkf.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class PersonStoreTest {

    private final PersonStore store = new PersonStore();

    @Test
    void findsAPersonThatWasSaved() {
        Person ada = new Person(1L, "Ada", null, null, null, null, null);

        store.save(ada);

        assertThat(store.find(1L)).contains(ada);
    }

    @Test
    void doesNotFindAPersonThatWasNeverSaved() {
        assertThat(store.find(404L)).isEmpty();
    }

    @Test
    void savingAnExistingPersonMergesInsteadOfReplacing() {
        store.save(new Person(1L, "Ada", null, null, null, null, List.of(new PersonReference(5L))));

        Person saved = store.save(new Person(1L, null, LocalDate.of(1815, 12, 10), null, null, null, null));

        assertThat(saved.name()).isEqualTo("Ada");
        assertThat(saved.birthDate()).isEqualTo(LocalDate.of(1815, 12, 10));
        assertThat(saved.children()).containsExactly(new PersonReference(5L));
        assertThat(store.find(1L)).contains(saved);
    }

    @Test
    void simultaneousPostsOfTheSamePersonDoNotLoseData() {
        int people = 1_000;

        try (ExecutorService executor = Executors.newFixedThreadPool(8)) {
            for (long id = 1; id <= people; id++) {
                Person withName = new Person(id, "name", null, null, null, null, null);
                Person withBirthDate = new Person(id, null, LocalDate.of(2000, 1, 1), null, null, null, null);
                executor.submit(() -> store.save(withName));
                executor.submit(() -> store.save(withBirthDate));
            }
        } // closing the executor waits for all submitted saves to finish

        for (long id = 1; id <= people; id++) {
            Person stored = store.find(id).orElseThrow();
            assertThat(stored.name()).as("name of person %d", id).isEqualTo("name");
            assertThat(stored.birthDate()).as("birth date of person %d", id).isEqualTo(LocalDate.of(2000, 1, 1));
        }
    }
}
