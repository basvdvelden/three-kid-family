package nl.bas.tkf.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.LocalDate;
import java.util.List;
import nl.bas.tkf.domain.IntegrityViolationException;
import nl.bas.tkf.domain.Person;
import nl.bas.tkf.domain.PersonStore;
import nl.bas.tkf.domain.ThreeKidFamilyFinder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@WebMvcTest(PersonController.class)
class PersonControllerTest {

    private static final String PERSON_JSON = """
            {
              "id": 42,
              "name": "Ada Lovelace",
              "birthDate": "1815-12-10",
              "parent1": { "id": 1 },
              "parent2": { "id": 2 },
              "partner": { "id": 99 },
              "children": [{ "id": 77 }, { "id": 78 }]
            }
            """;

    private static final Person PERSON = new Person(
            42L, "Ada Lovelace", LocalDate.of(1815, 12, 10), 1L, 2L, 99L, List.of(77L, 78L));

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private PersonStore store;

    @MockitoBean
    private ThreeKidFamilyFinder finder;

    @Test
    void savesThePostedPerson() {
        given(finder.findMatchingPeople()).willReturn(List.of());

        post(PERSON_JSON);

        verify(store).save(PERSON);
    }

    @Test
    void repliesOkWithEverythingWeKnowAboutThePeopleThatMatch() {
        Person other = new Person(99L, null, null, null, null, 42L, List.of(77L, 78L));
        given(finder.findMatchingPeople()).willReturn(List.of(PERSON, other));

        assertThat(post(PERSON_JSON))
                .hasStatusOk()
                .bodyJson().isStrictlyEqualTo("""
                        [
                          {
                            "id": 42,
                            "name": "Ada Lovelace",
                            "birthDate": "1815-12-10",
                            "parent1": { "id": 1 },
                            "parent2": { "id": 2 },
                            "partner": { "id": 99 },
                            "children": [{ "id": 77 }, { "id": 78 }]
                          },
                          {
                            "id": 99,
                            "name": null,
                            "birthDate": null,
                            "parent1": null,
                            "parent2": null,
                            "partner": { "id": 42 },
                            "children": [{ "id": 77 }, { "id": 78 }]
                          }
                        ]
                        """);
    }

    @Test
    void repliesWith444AndNoBodyWhenNobodyMatches() {
        given(finder.findMatchingPeople()).willReturn(List.of());

        assertThat(post(PERSON_JSON))
                .hasStatus(444)
                .body().isEmpty();
    }

    @Test
    void repliesWith409AndTheReasonWhenThePersonContradictsAStoredRelation() {
        given(store.save(PERSON)).willThrow(new IntegrityViolationException(
                "Person 42 cannot have partner 99: person 99 already has partner 5"));

        assertThat(post(PERSON_JSON))
                .hasStatus(409)
                .bodyJson().extractingPath("$.detail")
                .isEqualTo("Person 42 cannot have partner 99: person 99 already has partner 5");
        verifyNoInteractions(finder);
    }

    @Test
    void repliesWith400AndTheReasonWhenTheIdIsMissing() {
        assertThat(post("{ \"name\": \"Nobody\" }"))
                .hasStatus(400)
                .bodyJson().extractingPath("$.detail").isEqualTo("id is required");
        verifyNoInteractions(store, finder);
    }

    @Test
    void repliesWith400WhenAReferencedPersonHasNoId() {
        assertThat(post("{ \"id\": 42, \"partner\": {} }"))
                .hasStatus(400)
                .bodyJson().extractingPath("$.detail").isEqualTo("A referenced person needs an id");
        verifyNoInteractions(store, finder);
    }

    @Test
    void repliesWith400WhenTheBodyIsNotJson() {
        assertThat(post("this is not json")).hasStatus(400);
        verifyNoInteractions(store, finder);
    }

    @Test
    void deletesThePeopleWithTheGivenIdsAndRepliesWith204() {
        assertThat(delete("[17, 99, 2137]"))
                .hasStatus(204)
                .body().isEmpty();

        verify(store).delete(List.of(17L, 99L, 2137L));
        verifyNoInteractions(finder);
    }

    @Test
    void repliesWith204WhenThereAreNoIdsToDelete() {
        assertThat(delete("[]")).hasStatus(204);
    }

    @Test
    void repliesWith400WhenAnIdToDeleteIsNull() {
        assertThat(delete("[17, null]"))
                .hasStatus(400)
                .bodyJson().extractingPath("$.detail").isEqualTo("An id to delete cannot be null");
        verifyNoInteractions(store);
    }

    @Test
    void repliesWith400WhenWhatToDeleteIsNotAListOfIds() {
        assertThat(delete("{ \"id\": 17 }")).hasStatus(400);
        assertThat(delete("[\"seventeen\"]")).hasStatus(400);
        assertThat(delete("17")).hasStatus(400);
        verifyNoInteractions(store);
    }

    private MvcTestResult delete(String body) {
        return mvc.delete().uri("/api/v1/people").contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private MvcTestResult post(String body) {
        return mvc.post().uri("/api/v1/people").contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }
}
