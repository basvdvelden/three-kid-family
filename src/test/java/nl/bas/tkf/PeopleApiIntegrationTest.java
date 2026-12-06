package nl.bas.tkf;

import static nl.bas.tkf.Family.AN_ADULT;
import static nl.bas.tkf.Family.A_CHILD;
import static nl.bas.tkf.PersonJson.person;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * The whole application with real HTTP: what a client posts and what it gets back. The store lives as long as the
 * application, so every test gets its own application. Boundaries of the rules, like turning 18 today, are tested
 * in the unit tests; here the birth dates are years away from them.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@ContextConfiguration(initializers = IsolatedIgnoreListFile.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class PeopleApiIntegrationTest {

    @Autowired
    private RestTestClient client;

    @Test
    void repliesWith444AndNoBodyWhenNobodyMatches() {
        post(person(1).named("Ada").bornOn(AN_ADULT))
                .expectStatus().isEqualTo(444)
                .expectBody().isEmpty();
    }

    @Test
    void repliesWithBothParentsAsSoonAsOneOfTheirThreeChildrenIsKnownToBeUnder18() {
        Family family = new Family(0);

        postAndExpectNoMatch(family.parent1);
        postAndExpectNoMatch(family.parent2);
        postAndExpectNoMatch(family.olderChild);
        postAndExpectNoMatch(family.oldestChild);

        post(family.youngChild)
                .expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_JSON)
                .expectBody().json(PersonJson.returned(family.parent1, family.parent2), JsonCompareMode.STRICT);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("ordersToPostAFamilyIn")
    void repliesWithBothParentsWhateverTheOrderThePeopleArePostedIn(
            String order, Function<Family, List<PersonJson>> orderOfPosts) {
        Family family = new Family(0);
        List<PersonJson> posts = orderOfPosts.apply(family);

        posts.subList(0, posts.size() - 1).forEach(this::postAcceptingAnyAnswer);

        postAndExpectMatches(posts.getLast(), family.parent1, family.parent2);
    }

    static Stream<Arguments> ordersToPostAFamilyIn() {
        return Stream.of(
                order("parents first",
                        f -> List.of(f.parent1, f.parent2, f.youngChild, f.olderChild, f.oldestChild)),
                order("children first",
                        f -> List.of(f.youngChild, f.olderChild, f.oldestChild, f.parent1, f.parent2)),
                order("one parent, the children, the other parent",
                        f -> List.of(f.parent1, f.youngChild, f.olderChild, f.oldestChild, f.parent2)),
                order("interleaved",
                        f -> List.of(f.youngChild, f.parent1, f.olderChild, f.parent2, f.oldestChild)),
                order("the other way around",
                        f -> List.of(f.oldestChild, f.olderChild, f.youngChild, f.parent2, f.parent1)));
    }

    private static Arguments order(String name, Function<Family, List<PersonJson>> orderOfPosts) {
        return Arguments.of(name, orderOfPosts);
    }

    @Test
    void repliesWithAllMatchingPeopleAndNotOnlyWithTheFamilyThatWasJustPosted() {
        Family first = new Family(0);
        Family second = new Family(100);
        postAll(first.all());
        postAll(second.all());

        postAndExpectMatches(person(999), first.parent1, first.parent2, second.parent1, second.parent2);
    }

    @Test
    void findsAParentWhoNeverPostedAndShowsWhatIsKnownAboutThem() {
        PersonJson parent1 = person(1).named("Ada").bornOn(AN_ADULT).withPartner(2).withChildren(11, 12, 13);
        postAndExpectNoMatch(parent1);
        postAndExpectNoMatch(person(11).bornOn(A_CHILD).withParent(2));
        postAndExpectNoMatch(person(12).bornOn(A_CHILD).withParent(2));

        postAndExpectMatches(person(13).bornOn(A_CHILD).withParent(2),
                parent1,
                person(2).withPartner(1).withChildren(11, 12, 13));
    }

    @Test
    void onlyTakesTheIdOfAReferencedPerson() {
        Family family = new Family(0);
        post("""
                {
                  "id": 1, "name": "Ada", "birthDate": "%s",
                  "partner": { "id": 2, "name": "Ignored", "birthDate": "1900-01-01" },
                  "children": [{ "id": 11, "name": "Ignored" }, { "id": 12 }, { "id": 13 }]
                }
                """.formatted(AN_ADULT)).expectStatus().isEqualTo(444);
        postAndExpectNoMatch(family.youngChild);
        postAndExpectNoMatch(family.olderChild);

        postAndExpectMatches(family.oldestChild,
                family.parent1,
                person(2).withPartner(1).withChildren(11, 12, 13));
    }

    @Test
    void keepsWhatWasPostedEarlierWhenALaterPostOnlyAddsRelations() {
        Family family = new Family(0);
        postAndExpectNoMatch(person(1).named("Ada").bornOn(AN_ADULT));
        postAndExpectNoMatch(person(11).named("Cleo").bornOn(A_CHILD));
        postAndExpectNoMatch(person(1).withPartner(2).withChildren(11, 12, 13));

        postAndExpectMatches(person(2).named("Ben").bornOn(AN_ADULT).withPartner(1).withChildren(11, 12, 13),
                family.parent1, family.parent2);

        postAndExpectMatches(person(11).withParents(1, 2), family.parent1, family.parent2);
    }

    @Test
    void stopsAndStartsMatchingWhenTheBirthDateOfTheOnlyChildUnder18Changes() {
        Family family = new Family(0);
        postAll(family.all());

        postAndExpectNoMatch(person(11).bornOn(AN_ADULT));
        postAndExpectMatches(person(11).bornOn(A_CHILD), family.parent1, family.parent2);
    }

    @Test
    void stopsMatchingAParentWhoGetsAFourthChildButNotTheirPartner() {
        Family family = new Family(0);
        postAll(family.all());

        postAndExpectMatches(person(14).bornOn(A_CHILD).withParent(1), family.parent2);

        postAndExpectNoMatch(person(14).withParents(1, 2));
    }

    @Test
    void rejectsAPersonWhosePartnerAlreadyHasADifferentPartner() {
        Family family = new Family(0);
        postAll(family.all());

        post(person(3).withPartner(2))
                .expectStatus().isEqualTo(409)
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.status").isEqualTo(409)
                .jsonPath("$.detail").isEqualTo("Person 3 cannot have partner 2: person 2 already has partner 1");
    }

    @Test
    void storesNothingOfARejectedPost() {
        Family family = new Family(0);
        postAll(family.all());

        // Her parents are 1 and 2, and both list her as a child. Parent 2 cannot be swapped for 9.
        post(person(11).bornOn(AN_ADULT).withParents(1, 9)).expectStatus().isEqualTo(409);

        // Had the new birth date been stored, nobody would be under 18 anymore.
        postAndExpectMatches(family.parent1, family.parent1, family.parent2);
    }

    @Test
    void staysCorrectWhenManyFamiliesArePostedAtTheSameTime() throws Exception {
        List<Family> families = IntStream.range(0, 40).mapToObj(i -> new Family(i * 100L)).toList();
        List<PersonJson> posts = new ArrayList<>(families.stream().flatMap(family -> family.all().stream()).toList());
        Collections.shuffle(posts, new Random(1));

        try (ExecutorService clients = Executors.newFixedThreadPool(8)) {
            List<Future<?>> answers = new ArrayList<>();
            for (PersonJson post : posts) {
                answers.add(clients.submit(() -> postAcceptingAnyAnswer(post)));
            }
            for (Future<?> answer : answers) {
                answer.get();
            }
        }

        PersonJson[] allParents = families.stream()
                .flatMap(family -> Stream.of(family.parent1, family.parent2))
                .toArray(PersonJson[]::new);
        postAndExpectMatches(person(99999), allParents);
    }

    @Test
    void repliesWith204AndNoBodyWhenPeopleAreDeleted() {
        delete("[1, 2, 404]")
                .expectStatus().isNoContent()
                .expectBody().isEmpty();
    }

    @Test
    void stopsMatchingAFamilyThatLosesAChildAndIgnoresTheChildWhenItIsPostedAgain() {
        Family family = new Family(0);
        postAll(family.all());

        delete("[13]").expectStatus().isNoContent();

        postAndExpectNoMatch(person(999)); // two children are left
        postAndExpectNoMatch(family.oldestChild); // ignored
        postAndExpectNoMatch(family.parent1); // lists the deleted child again, which is ignored
        postAndExpectNoMatch(family.parent2);
    }

    @Test
    void stopsMatchingAPartnerOfADeletedPersonAndIgnoresThemWhenTheyArePostedAgain() {
        Family family = new Family(0);
        postAll(family.all());

        delete("[2]").expectStatus().isNoContent();

        postAndExpectNoMatch(person(999)); // the other partner has no partner anymore
        postAndExpectNoMatch(family.parent2); // ignored
        postAndExpectNoMatch(family.parent1); // names the deleted partner again, which is ignored
    }

    @Test
    void ignoresPeopleWhoWereDeletedBeforeTheyWereEverPosted() {
        Family family = new Family(0);
        delete("[13]").expectStatus().isNoContent();

        family.all().forEach(this::postAndExpectNoMatch);
    }

    @Test
    void stillFindsTheOtherFamiliesWhenSomebodyIsDeleted() {
        Family first = new Family(0);
        Family second = new Family(100);
        postAll(first.all());
        postAll(second.all());

        delete("[13, 404]").expectStatus().isNoContent();

        postAndExpectMatches(person(999), second.parent1, second.parent2);
    }

    private RestTestClient.ResponseSpec delete(String idsJson) {
        return client.method(HttpMethod.DELETE).uri("/api/v1/people")
                .contentType(MediaType.APPLICATION_JSON)
                .body(idsJson)
                .exchange();
    }

    private RestTestClient.ResponseSpec post(Object person) {
        return client.post().uri("/api/v1/people")
                .contentType(MediaType.APPLICATION_JSON)
                .body(person.toString())
                .exchange();
    }

    private void postAndExpectNoMatch(PersonJson person) {
        post(person).expectStatus().isEqualTo(444).expectBody().isEmpty();
    }

    private void postAndExpectMatches(PersonJson person, PersonJson... matches) {
        post(person).expectStatus().isOk()
                .expectBody().json(PersonJson.returned(matches), JsonCompareMode.STRICT);
    }

    /** For posts of which the answer is not interesting, because it depends on what was posted before. */
    private void postAcceptingAnyAnswer(PersonJson person) {
        post(person).expectStatus().value(status -> assertThat(status).isIn(200, 444));
    }

    private void postAll(List<PersonJson> people) {
        people.forEach(this::postAcceptingAnyAnswer);
    }
}
