package nl.bas.tkf.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class PersonTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void readsTheExampleFromTheAssignment() {
        String json = """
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

        Person person = jsonMapper.readValue(json, Person.class);

        assertThat(person).isEqualTo(new Person(
                42L,
                "Ada Lovelace",
                LocalDate.of(1815, 12, 10),
                new PersonReference(1L),
                new PersonReference(2L),
                new PersonReference(99L),
                List.of(new PersonReference(77L), new PersonReference(78L))));
    }

    @Test
    void writesExactlyTheFieldsOfTheAssignment() {
        String json = """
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
        Person person = jsonMapper.readValue(json, Person.class);

        String written = jsonMapper.writeValueAsString(person);

        assertThat(jsonMapper.readTree(written)).isEqualTo(jsonMapper.readTree(json));
    }

    @Test
    void capturesOnlyTheIdOfAReferencedPerson() {
        String json = """
                {
                  "id": 42,
                  "partner": { "id": 99, "name": "Charles Babbage", "birthDate": "1791-12-26" },
                  "children": [{ "id": 77, "name": "Byron King-Noel" }]
                }
                """;

        Person person = jsonMapper.readValue(json, Person.class);

        assertThat(person.partner()).isEqualTo(new PersonReference(99L));
        assertThat(person.children()).containsExactly(new PersonReference(77L));
    }

    @Test
    void onlyTheIdIsMandatory() {
        Person person = jsonMapper.readValue("{ \"id\": 42 }", Person.class);

        assertThat(person.id()).isEqualTo(42L);
        assertThat(person.name()).isNull();
        assertThat(person.birthDate()).isNull();
        assertThat(person.parent1()).isNull();
        assertThat(person.parent2()).isNull();
        assertThat(person.partner()).isNull();
        assertThat(person.children()).isEmpty();
    }

    @Test
    void rejectsAPersonWithoutId() {
        assertThatThrownBy(() -> jsonMapper.readValue("{ \"name\": \"Nobody\" }", Person.class))
                .hasMessageContaining("id is required");
    }

    @Test
    void rejectsAReferenceWithoutId() {
        assertThatThrownBy(() -> jsonMapper.readValue("{ \"id\": 1, \"partner\": {} }", Person.class))
                .hasMessageContaining("id is required");
    }

    @Test
    void listingTheSameChildTwiceCountsAsOneChild() {
        PersonReference child = new PersonReference(7L);

        Person person = new Person(1L, null, null, null, null, null, List.of(child, child));

        assertThat(person.children()).containsExactly(child);
    }

    @Test
    void rejectsNullChildren() {
        List<PersonReference> children = Arrays.asList(new PersonReference(7L), null);

        assertThatThrownBy(() -> new Person(1L, null, null, null, null, null, children))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void mergingAnUpdateWithoutFieldsKeepsEverythingWeKnow() {
        Person known = new Person(1L, "Ada", LocalDate.of(1815, 12, 10),
                new PersonReference(2L), new PersonReference(3L), new PersonReference(4L),
                List.of(new PersonReference(5L)));

        Person merged = known.mergedWith(new Person(1L, null, null, null, null, null, null));

        assertThat(merged).isEqualTo(known);
    }

    @Test
    void mergingAnUpdateReplacesTheFieldsItContains() {
        Person known = new Person(1L, "Ada", LocalDate.of(1815, 12, 10),
                new PersonReference(2L), new PersonReference(3L), new PersonReference(4L),
                List.of(new PersonReference(5L)));
        Person update = new Person(1L, "Ada King", LocalDate.of(1816, 1, 1),
                new PersonReference(20L), new PersonReference(30L), new PersonReference(40L),
                List.of(new PersonReference(50L), new PersonReference(60L)));

        assertThat(known.mergedWith(update)).isEqualTo(update);
    }

    @Test
    void mergingFillsInFieldsThatWereUnknownSoFar() {
        Person known = new Person(1L, "Ada", null, null, null, null, null);
        Person update = new Person(1L, null, LocalDate.of(1815, 12, 10), null, null, new PersonReference(4L), null);

        Person merged = known.mergedWith(update);

        assertThat(merged.name()).isEqualTo("Ada");
        assertThat(merged.birthDate()).isEqualTo(LocalDate.of(1815, 12, 10));
        assertThat(merged.partner()).isEqualTo(new PersonReference(4L));
    }

    @Test
    void mergingAnEmptyListOfChildrenKeepsTheKnownChildren() {
        Person known = new Person(1L, null, null, null, null, null, List.of(new PersonReference(5L)));

        Person merged = known.mergedWith(new Person(1L, null, null, null, null, null, List.of()));

        assertThat(merged.children()).containsExactly(new PersonReference(5L));
    }

    @Test
    void cannotMergeADifferentPerson() {
        Person known = new Person(1L, null, null, null, null, null, null);
        Person other = new Person(2L, null, null, null, null, null, null);

        assertThatThrownBy(() -> known.mergedWith(other)).isInstanceOf(IllegalArgumentException.class);
    }
}
