package nl.bas.tkf.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import nl.bas.tkf.domain.Person;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

class PersonDtoTest {

    /** The example person from the assignment. */
    private static final String EXAMPLE_JSON = """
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

    private static final Person EXAMPLE_PERSON = new Person(
            42L, "Ada Lovelace", LocalDate.of(1815, 12, 10), 1L, 2L, 99L, List.of(77L, 78L));

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void readsTheExampleFromTheAssignment() {
        Person person = read(EXAMPLE_JSON);

        assertThat(person).isEqualTo(EXAMPLE_PERSON);
    }

    @Test
    void writesExactlyTheFieldsOfTheAssignment() {
        String written = jsonMapper.writeValueAsString(PersonDto.from(EXAMPLE_PERSON));

        assertThat(jsonMapper.readTree(written)).isEqualTo(jsonMapper.readTree(EXAMPLE_JSON));
    }

    @Test
    void onlyTheIdIsMandatory() {
        Person person = read("{ \"id\": 42 }");

        assertThat(person).isEqualTo(new Person(42L, null, null, null, null, null, List.of()));
    }

    @Test
    void anUnknownPersonIsWrittenWithoutRelations() {
        String written = jsonMapper.writeValueAsString(
                PersonDto.from(new Person(42L, null, null, null, null, null, null)));

        assertThat(jsonMapper.readTree(written)).isEqualTo(jsonMapper.readTree("""
                { "id": 42, "name": null, "birthDate": null,
                  "parent1": null, "parent2": null, "partner": null, "children": [] }
                """));
    }

    @Test
    void capturesOnlyTheIdOfAReferencedPerson() {
        Person person = read("""
                {
                  "id": 42,
                  "partner": { "id": 99, "name": "Charles Babbage", "birthDate": "1791-12-26" },
                  "children": [{ "id": 77, "name": "Byron King-Noel" }]
                }
                """);

        assertThat(person.partnerId()).isEqualTo(99L);
        assertThat(person.childIds()).containsExactly(77L);
    }

    @Test
    void ignoresEmptyEntriesInTheChildren() {
        Person person = read("{ \"id\": 42, \"children\": [null, { \"id\": 77 }] }");

        assertThat(person.childIds()).containsExactly(77L);
    }

    @Test
    void rejectsAPersonWithoutId() {
        assertThatThrownBy(() -> read("{ \"name\": \"Nobody\" }"))
                .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                    assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(exception.getReason()).isEqualTo("id is required");
                });
    }

    @Test
    void rejectsAReferenceWithoutId() {
        assertThatThrownBy(() -> read("{ \"id\": 42, \"partner\": {} }"))
                .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                    assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(exception.getReason()).isEqualTo("A referenced person needs an id");
                });
    }

    @Test
    void rejectsAPersonWhoIsTheirOwnPartner() {
        assertRejectedWith("{ \"id\": 42, \"partner\": { \"id\": 42 } }", "Person 42 cannot be their own partner");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{ \"id\": 42, \"parent1\": { \"id\": 42 } }",
            "{ \"id\": 42, \"parent1\": { \"id\": 1 }, \"parent2\": { \"id\": 42 } }"})
    void rejectsAPersonWhoIsTheirOwnParent(String json) {
        assertRejectedWith(json, "Person 42 cannot be their own parent");
    }

    @Test
    void rejectsAPersonWhoIsTheirOwnChild() {
        assertRejectedWith(
                "{ \"id\": 42, \"children\": [{ \"id\": 77 }, { \"id\": 42 }] }", "Person 42 cannot be their own child");
    }

    private void assertRejectedWith(String json, String reason) {
        assertThatThrownBy(() -> read(json))
                .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                    assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(exception.getReason()).isEqualTo(reason);
                });
    }

    private Person read(String json) {
        return jsonMapper.readValue(json, PersonDto.class).toPerson();
    }
}
