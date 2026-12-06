package nl.bas.tkf;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ContextConfiguration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Posts a shuffled stream of families to the running application from concurrent clients and reports
 * throughput and latency, also per stage of how full the store is, to show how the cost grows with the
 * number of people. Not part of the normal test run; start it with {@code ./gradlew loadTest}.
 *
 * <p>Settings, as {@code -D} options on the Gradle command line:
 * <ul>
 *   <li>{@code load.families}: number of families to post, about 5 posts each (default 5000)</li>
 *   <li>{@code load.clients}: number of concurrent clients (default 16)</li>
 *   <li>{@code load.threeKidShare}: share of families with exactly three children, so the share of
 *       families that match (default 0.02)</li>
 * </ul>
 * Add {@code -Pprofile} to record a Java Flight Recording in {@code build/load.jfr}.
 *
 * <p>At the end the set of people that match is compared to the set that the generator expects.
 */
@Tag("load")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ContextConfiguration(initializers = IsolatedIgnoreListFile.class)
class LoadTest {

    private static final int FAMILIES = Integer.getInteger("load.families", 5_000);
    private static final int CLIENTS = Integer.getInteger("load.clients", 16);
    private static final double THREE_KID_SHARE = Double.parseDouble(System.getProperty("load.threeKidShare", "0.02"));
    private static final int STAGES = 10;

    private final LocalDate today = LocalDate.now();
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @LocalServerPort
    private int port;

    @Test
    void postsFamiliesConcurrentlyAndReportsThroughputAndLatency() throws Exception {
        Set<Long> expectedMatches = new TreeSet<>();
        List<String> posts = generatePosts(expectedMatches);

        HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
        long[] latencies = new long[posts.size()];
        AtomicInteger next = new AtomicInteger();
        AtomicLong responseBytes = new AtomicLong();
        AtomicInteger okResponses = new AtomicInteger();
        AtomicInteger noResponses = new AtomicInteger();
        AtomicInteger unexpectedResponses = new AtomicInteger();

        long start = System.nanoTime();
        try (ExecutorService clients = Executors.newFixedThreadPool(CLIENTS)) {
            for (int i = 0; i < CLIENTS; i++) {
                clients.submit(() -> {
                    int index;
                    while ((index = next.getAndIncrement()) < posts.size()) {
                        long requestStart = System.nanoTime();
                        HttpResponse<byte[]> response = post(client, posts.get(index));
                        latencies[index] = System.nanoTime() - requestStart;
                        responseBytes.addAndGet(response.body().length);
                        switch (response.statusCode()) {
                            case 200 -> okResponses.incrementAndGet();
                            case 444 -> noResponses.incrementAndGet();
                            default -> unexpectedResponses.incrementAndGet();
                        }
                    }
                    return null;
                });
            }
        }
        double seconds = (System.nanoTime() - start) / 1e9;

        report(posts.size(), seconds, latencies, responseBytes.get(), okResponses.get(), noResponses.get());

        assertThat(unexpectedResponses).hasValue(0);
        assertThat(matchingIds(client)).isEqualTo(expectedMatches);
    }

    /** Re-posts a person we know with only its id, which changes nothing, to read who matches now. */
    private Set<Long> matchingIds(HttpClient client) {
        HttpResponse<byte[]> response = post(client, "{\"id\":1}");
        Set<Long> ids = new TreeSet<>();
        if (response.statusCode() == 200) {
            for (JsonNode person : jsonMapper.readTree(response.body())) {
                ids.add(person.get("id").asLong());
            }
        }
        return ids;
    }

    private HttpResponse<byte[]> post(HttpClient client, String body) {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/people"))
                .header("Content-Type", "application/json")
                .timeout(Duration.ofMinutes(5))
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        try {
            return client.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Every family has two parents who name each other and their children, and the children who name both
     * parents. The posts of all families are shuffled, so people are often referred to before they are posted.
     *
     * @param expectedMatches receives the ids of the people who should match once everything is posted
     */
    private List<String> generatePosts(Set<Long> expectedMatches) {
        Random random = new Random(42);
        List<String> posts = new ArrayList<>();
        for (int family = 0; family < FAMILIES; family++) {
            long parent1 = 10L * family + 1;
            long parent2 = 10L * family + 2;
            int childCount = random.nextDouble() < THREE_KID_SHARE ? 3 : new int[] {0, 1, 2, 4}[random.nextInt(4)];
            List<Long> children = new ArrayList<>();
            for (int child = 0; child < childCount; child++) {
                children.add(10L * family + 3 + child);
            }

            boolean oneChildUnder18 = false;
            for (long child : children) {
                LocalDate birthDate = today.minusYears(random.nextInt(25)).minusDays(random.nextInt(365));
                oneChildUnder18 |= Period.between(birthDate, today).getYears() < 18;
                posts.add(person(child, "Child " + child, birthDate, parent1, parent2, null, List.of()));
            }
            posts.add(person(parent1, "Parent " + parent1, adultBirthDate(random), null, null, parent2, children));
            posts.add(person(parent2, "Parent " + parent2, adultBirthDate(random), null, null, parent1, children));

            if (childCount == 3 && oneChildUnder18) {
                expectedMatches.addAll(List.of(parent1, parent2));
            }
        }
        Collections.shuffle(posts, random);
        return posts;
    }

    private LocalDate adultBirthDate(Random random) {
        return today.minusYears(30 + random.nextInt(20)).minusDays(random.nextInt(365));
    }

    private static String person(long id, String name, LocalDate birthDate,
                                 Long parent1, Long parent2, Long partner, List<Long> children) {
        StringBuilder json = new StringBuilder("{\"id\":").append(id)
                .append(",\"name\":\"").append(name).append('"')
                .append(",\"birthDate\":\"").append(birthDate).append('"');
        if (parent1 != null) {
            json.append(",\"parent1\":{\"id\":").append(parent1).append('}');
        }
        if (parent2 != null) {
            json.append(",\"parent2\":{\"id\":").append(parent2).append('}');
        }
        if (partner != null) {
            json.append(",\"partner\":{\"id\":").append(partner).append('}');
        }
        json.append(",\"children\":[")
                .append(children.stream().map(child -> "{\"id\":" + child + "}").collect(Collectors.joining(",")))
                .append("]}");
        return json.toString();
    }

    private void report(int requests, double seconds, long[] latencies, long responseBytes, int ok, int noResponse) {
        long[] sorted = latencies.clone();
        Arrays.sort(sorted);
        System.out.printf("%n=== Load test: %d families, %d requests, %d clients, "
                + "%.0f%% of families with three children ===%n",
                FAMILIES, requests, CLIENTS, THREE_KID_SHARE * 100);
        System.out.printf("total time      %.1f s%n", seconds);
        System.out.printf("throughput      %.0f requests/s%n", requests / seconds);
        System.out.printf("latency         p50 %.2f ms   p95 %.2f ms   p99 %.2f ms   max %.1f ms%n",
                millis(sorted[sorted.length / 2]), millis(sorted[sorted.length * 95 / 100]),
                millis(sorted[sorted.length * 99 / 100]), millis(sorted[sorted.length - 1]));
        System.out.printf("responses       %d x 200, %d x 444, average %.0f bytes%n",
                ok, noResponse, (double) responseBytes / requests);
        System.out.print("mean latency per stage of the run (a growing number means the cost grows with the store):\n");
        for (int stage = 0; stage < STAGES; stage++) {
            int from = requests * stage / STAGES;
            int to = requests * (stage + 1) / STAGES;
            double mean = Arrays.stream(latencies, from, to).average().orElse(0);
            System.out.printf("  %3d%%-%3d%%   %.2f ms%n",
                    stage * 100 / STAGES, (stage + 1) * 100 / STAGES, mean / 1e6);
        }
        System.out.println();
    }

    private static double millis(long nanos) {
        return nanos / 1e6;
    }
}
