package nl.bas.tkf;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * What the API answers to requests it cannot use. Nothing that is rejected is stored,
 * so all these tests can share one application.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class PeopleApiErrorsIntegrationTest {

    @Autowired
    private RestTestClient client;

    @Test
    void repliesWith400AndTheReasonWhenThePersonHasNoId() {
        post("{ \"name\": \"Nobody\" }")
                .expectStatus().isBadRequest()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.status").isEqualTo(400)
                .jsonPath("$.detail").isEqualTo("id is required");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "this is not json",
            "[]",
            "{ \"id\": \"seventeen\" }",
            "{ \"id\": 1, \"birthDate\": \"yesterday\" }",
            "{ \"id\": 1, \"children\": \"2\" }",
            "{ \"id\": 1, \"partner\": 2 }"})
    void repliesWith400WhenTheBodyIsNotAPersonAsDescribed(String body) {
        post(body).expectStatus().isBadRequest();
    }

    @Test
    void repliesWith400WhenThereIsNoBody() {
        client.post().uri("/api/v1/people")
                .contentType(MediaType.APPLICATION_JSON)
                .exchange()
                .expectStatus().isBadRequest();
    }

    @Test
    void repliesWith415WhenTheBodyIsNotJson() {
        client.post().uri("/api/v1/people")
                .contentType(MediaType.TEXT_PLAIN)
                .body("{ \"id\": 1 }")
                .exchange()
                .expectStatus().isEqualTo(415);
    }

    @Test
    void repliesWith405WhenPeopleAreRequestedInsteadOfPosted() {
        client.get().uri("/api/v1/people").exchange().expectStatus().isEqualTo(405);
    }

    private RestTestClient.ResponseSpec post(String body) {
        return client.post().uri("/api/v1/people")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .exchange();
    }
}
