package nl.bas.tkf.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class IgnoreListTest {

    @TempDir
    Path directory;

    @Test
    void ignoresTheIdsThatWereAdded() {
        IgnoreList list = IgnoreList.inMemory();

        list.add(List.of(1L, 2L));

        assertThat(list.contains(1L)).isTrue();
        assertThat(list.contains(2L)).isTrue();
        assertThat(list.contains(3L)).isFalse();
    }

    @Test
    void doesNotNeedTheFileToExistAndDoesNotCreateItUntilIdsAreAdded() {
        Path file = directory.resolve("not").resolve("there").resolve("ids.txt");

        IgnoreList list = IgnoreList.persistedIn(file);
        list.add(List.of());

        assertThat(list.contains(1L)).isFalse();
        assertThat(directory.resolve("not")).doesNotExist();
    }

    @Test
    void remembersTheIdsWhenItIsCreatedAgainFromTheSameFile() {
        Path file = directory.resolve("ids.txt");
        IgnoreList.persistedIn(file).add(List.of(1L, 2L));
        IgnoreList.persistedIn(file).add(List.of(3L));

        IgnoreList afterRestart = IgnoreList.persistedIn(file);

        assertThat(List.of(1L, 2L, 3L)).allMatch(afterRestart::contains);
        assertThat(afterRestart.contains(4L)).isFalse();
    }

    @Test
    void createsTheDirectoriesOfTheFile() {
        Path file = directory.resolve("some").resolve("directories").resolve("ids.txt");

        IgnoreList.persistedIn(file).add(List.of(7L));

        assertThat(file).hasContent("7\n");
    }

    @Test
    void writesAnIdOnlyOnce() throws Exception {
        Path file = directory.resolve("ids.txt");
        IgnoreList list = IgnoreList.persistedIn(file);

        list.add(List.of(1L, 2L, 2L));
        list.add(List.of(2L, 3L));
        list.add(List.of(1L));

        assertThat(Files.readAllLines(file)).containsExactly("1", "2", "3");
    }

    @Test
    void ignoresBlankLines() throws Exception {
        Path file = directory.resolve("ids.txt");
        Files.writeString(file, "1\n\n  \n2\n");

        IgnoreList list = IgnoreList.persistedIn(file);

        assertThat(list.contains(1L)).isTrue();
        assertThat(list.contains(2L)).isTrue();
    }

    @Test
    void failsToStartWhenTheFileHasALineThatIsNotAnId() throws Exception {
        Path file = directory.resolve("ids.txt");
        Files.writeString(file, "1\nseventeen\n3\n");

        assertThatThrownBy(() -> IgnoreList.persistedIn(file))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("seventeen");
    }

    @Test
    void doesNotTrustTheLastLineWhenItWasNotWrittenCompletely() throws Exception {
        Path file = directory.resolve("ids.txt");
        Files.writeString(file, "1\n2\n345"); // the machine stopped while writing 3456

        IgnoreList list = IgnoreList.persistedIn(file);

        assertThat(list.contains(1L)).isTrue();
        assertThat(list.contains(2L)).isTrue();
        assertThat(list.contains(345L)).isFalse();
        assertThat(file).hasContent("1\n2\n");
    }

    @Test
    void doesNotGlueTheNextIdToALineThatWasNotWrittenCompletely() throws Exception {
        Path file = directory.resolve("ids.txt");
        Files.writeString(file, "1\n34");
        IgnoreList.persistedIn(file).add(List.of(5L));

        IgnoreList afterRestart = IgnoreList.persistedIn(file);

        assertThat(file).hasContent("1\n5\n");
        assertThat(afterRestart.contains(5L)).isTrue();
        assertThat(afterRestart.contains(345L)).isFalse();
    }

    @Test
    void addsNothingWhenTheIdsCannotBeWrittenDown() throws Exception {
        Path blocker = directory.resolve("a-file-where-a-directory-should-be");
        Files.writeString(blocker, "");
        IgnoreList list = IgnoreList.persistedIn(blocker.resolve("ids.txt"));

        assertThatThrownBy(() -> list.add(List.of(1L, 2L))).isInstanceOf(UncheckedIOException.class);

        assertThat(list.contains(1L)).isFalse();
        assertThat(list.contains(2L)).isFalse();
    }

    @Test
    void staysCorrectWhenSeveralThreadsAddIdsAtTheSameTime() throws Exception {
        Path file = directory.resolve("ids.txt");
        IgnoreList list = IgnoreList.persistedIn(file);

        try (ExecutorService executor = Executors.newFixedThreadPool(8)) {
            for (long from = 1; from <= 196; from += 5) { // the last one adds 196 up to 235
                // every thread adds ids that overlap with the ids of other threads
                List<Long> ids = LongStream.range(from, from + 40).boxed().toList();
                executor.submit(() -> list.add(ids));
            }
        }

        List<String> lines = Files.readAllLines(file);
        assertThat(lines).hasSize(235).doesNotHaveDuplicates();
        IgnoreList afterRestart = IgnoreList.persistedIn(file);
        assertThat(LongStream.rangeClosed(1, 235)).allMatch(afterRestart::contains);
    }
}
