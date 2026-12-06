package nl.bas.tkf;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * The people are only kept in memory, but who was deleted is remembered in a file. These tests stop the
 * application and start a new one on the same file.
 */
class RestartIntegrationTest {

    @TempDir
    Path directory;

    @Test
    void peopleWhoWereDeletedStayIgnoredWhenTheApplicationRestarts() {
        Path file = directory.resolve("ignored-ids.txt");
        Family family = new Family(0);

        try (ConfigurableApplicationContext application = start(file)) {
            RestTestClient client = clientOf(application);
            client.method(HttpMethod.DELETE).uri("/api/v1/people")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body("[13]")
                    .exchange()
                    .expectStatus().isNoContent();
        }

        try (ConfigurableApplicationContext restarted = start(file)) {
            RestTestClient client = clientOf(restarted);
            for (PersonJson person : family.all()) {
                post(client, person).expectStatus().isEqualTo(444); // never three children: one is ignored
            }
        }
    }

    @Test
    void forgetsNobodyWhenTheApplicationRestartsOnAnotherFile() {
        Family family = new Family(0);

        try (ConfigurableApplicationContext application = start(directory.resolve("another-file.txt"))) {
            RestTestClient client = clientOf(application);
            family.all().forEach(person -> post(client, person));

            post(client, family.parent1).expectStatus().isOk(); // the same family does match
        }
    }

    /** Arguments, because they win from application.properties, which names the file that the real application uses. */
    private static ConfigurableApplicationContext start(Path ignoreListFile) {
        return new SpringApplicationBuilder(TkfApplication.class)
                .run("--server.port=0", "--tkf.ignore-list.file=" + ignoreListFile);
    }

    private static RestTestClient clientOf(ConfigurableApplicationContext application) {
        String port = application.getEnvironment().getProperty("local.server.port");
        return RestTestClient.bindToServer().baseUrl("http://localhost:" + port).build();
    }

    private static RestTestClient.ResponseSpec post(RestTestClient client, PersonJson person) {
        return client.post().uri("/api/v1/people")
                .contentType(MediaType.APPLICATION_JSON)
                .body(person.toString())
                .exchange();
    }
}
