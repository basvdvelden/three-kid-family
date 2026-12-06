package nl.bas.tkf.domain;

import static java.nio.file.StandardOpenOption.APPEND;
import static java.nio.file.StandardOpenOption.CREATE;
import static java.nio.file.StandardOpenOption.SYNC;
import static java.nio.file.StandardOpenOption.TRUNCATE_EXISTING;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * The ids of the people that were deleted. They are remembered forever: nobody with such an id is stored again,
 * and nobody keeps a reference to them. Safe to use from several threads.
 *
 * <p>All ids are kept in memory, so asking whether an id is ignored never touches the disk. A list that is
 * {@linkplain #persistedIn persisted} also appends every id that is added to a file, one id per line, and reads
 * that file when it is created. Only adding ids costs a write, once for all the ids that are added together.
 */
public class IgnoreList {

    private final Set<Long> ids = ConcurrentHashMap.newKeySet();
    private final Consumer<List<Long>> keep;

    /**
     * @param keep writes down ids that are new to the list, before they are added to it
     */
    private IgnoreList(Consumer<List<Long>> keep) {
        this.keep = keep;
    }

    /**
     * A list that is forgotten when the application stops.
     */
    public static IgnoreList inMemory() {
        return new IgnoreList(newIds -> { });
    }

    /**
     * A list that is kept in the given file, which does not need to exist yet: it is created, with its
     * directories, when the first ids are added.
     *
     * @throws UncheckedIOException  if the file cannot be read
     * @throws IllegalStateException if the file contains something that is not an id
     */
    public static IgnoreList persistedIn(Path file) {
        IgnoreList list = new IgnoreList(newIds -> append(file, newIds));
        list.ids.addAll(read(file));
        return list;
    }

    public boolean contains(long id) {
        return ids.contains(id);
    }

    /**
     * Adds ids to the list. When they cannot be written down, none of them is added.
     *
     * @throws UncheckedIOException if the ids cannot be written down
     */
    public synchronized void add(Collection<Long> idsToIgnore) {
        List<Long> newIds = idsToIgnore.stream().distinct().filter(id -> !ids.contains(id)).toList();
        if (newIds.isEmpty()) {
            return;
        }
        keep.accept(newIds);
        ids.addAll(newIds);
    }

    private static void append(Path file, List<Long> newIds) {
        String lines = newIds.stream().map(id -> id + "\n").collect(Collectors.joining());
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            // SYNC: the ids are on disk when this returns, so a delete that was answered is never forgotten
            Files.writeString(file, lines, CREATE, APPEND, SYNC);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot write the ignore list " + file, e);
        }
    }

    private static List<Long> read(Path file) {
        if (!Files.exists(file)) {
            return List.of();
        }
        try {
            String content = Files.readString(file);
            String completeLines = content.substring(0, content.lastIndexOf('\n') + 1);
            if (completeLines.length() < content.length()) {
                // The machine stopped while writing the last line, so that delete was never answered. Cut the
                // rest of that line off, or the next id would be added to it and become another id.
                Files.writeString(file, completeLines, TRUNCATE_EXISTING, SYNC);
            }
            return completeLines.lines().filter(line -> !line.isBlank()).map(line -> parse(line, file)).toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the ignore list " + file, e);
        }
    }

    private static long parse(String line, Path file) {
        try {
            return Long.parseLong(line.strip());
        } catch (NumberFormatException e) {
            throw new IllegalStateException("The ignore list " + file + " has a line that is not an id: " + line, e);
        }
    }
}
