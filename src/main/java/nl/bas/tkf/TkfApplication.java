package nl.bas.tkf;

import java.time.Clock;
import nl.bas.tkf.domain.IgnoreList;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class TkfApplication {

    public static void main(String[] args) {
        SpringApplication.run(TkfApplication.class, args);
    }

    /**
     * The clock that tells what day it is, so that tests can use a fixed one.
     */
    @Bean
    Clock clock() {
        return Clock.systemDefaultZone();
    }

    @Bean
    IgnoreList ignoreList() {
        return IgnoreList.inMemory();
    }

}
