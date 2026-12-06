package nl.bas.tkf;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Gives every application that a test starts its own ignore list file, that does not exist yet. That way a test
 * neither reads what somebody deleted while running the application, nor leaves ids behind for the next run.
 * Use it with {@code @ContextConfiguration(initializers = IsolatedIgnoreListFile.class)}.
 */
class IsolatedIgnoreListFile implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        try {
            Path directory = Files.createTempDirectory("tkf-ignore-list");
            Path file = directory.resolve("ignored-ids.txt");
            // Deleted in the reverse order of registering: the file first, then its directory.
            directory.toFile().deleteOnExit();
            file.toFile().deleteOnExit();
            TestPropertyValues.of("tkf.ignore-list.file=" + file).applyTo(context);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
