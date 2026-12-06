package nl.bas.tkf;

import java.nio.file.Path;
import java.time.Clock;
import nl.bas.tkf.domain.IgnoreList;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Kept apart from {@link TkfApplication}, so that tests of only a part of the application do not get these beans.
 */
@Configuration
class TkfConfiguration {

    /**
     * The clock that tells what day it is, so that tests can use a fixed one.
     */
    @Bean
    Clock clock() {
        return Clock.systemDefaultZone();
    }

    /**
     * The ignore list is kept in a file, so that deleted people stay deleted when the application restarts.
     */
    @Bean
    IgnoreList ignoreList(@Value("${tkf.ignore-list.file}") Path file) {
        return IgnoreList.persistedIn(file);
    }
}
