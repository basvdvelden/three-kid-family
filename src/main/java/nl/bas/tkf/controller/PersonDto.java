package nl.bas.tkf.controller;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import nl.bas.tkf.domain.Person;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * A person in the JSON shape of the API, used for both requests and responses.
 * Only the id is mandatory. Other people are referred to as {@code { "id": 99 }}
 * and only their id is captured.
 */
public record PersonDto(
        Long id,
        String name,
        LocalDate birthDate,
        Reference parent1,
        Reference parent2,
        Reference partner,
        List<Reference> children) {

    public record Reference(Long id) {
    }

    public static PersonDto from(Person person) {
        return new PersonDto(
                person.id(),
                person.name(),
                person.birthDate(),
                referenceTo(person.parent1Id()),
                referenceTo(person.parent2Id()),
                referenceTo(person.partnerId()),
                person.childIds().stream().map(PersonDto::referenceTo).toList());
    }

    /**
     * @throws ResponseStatusException with status 400 if the id of this person or of a referenced person is missing,
     *                                 or if this person refers to themselves
     */
    public Person toPerson() {
        if (id == null) {
            throw badRequest("id is required");
        }
        Person person = new Person(id, name, birthDate, idOf(parent1), idOf(parent2), idOf(partner), idsOf(children));
        rejectSelfReference(person);
        return person;
    }

    private static void rejectSelfReference(Person person) {
        if (person.hasPartner(person.id())) {
            throw badRequest("Person %d cannot be their own partner".formatted(person.id()));
        }
        if (person.parentIds().contains(person.id())) {
            throw badRequest("Person %d cannot be their own parent".formatted(person.id()));
        }
        if (person.hasChild(person.id())) {
            throw badRequest("Person %d cannot be their own child".formatted(person.id()));
        }
    }

    private static Reference referenceTo(Long id) {
        return id == null ? null : new Reference(id);
    }

    private static Long idOf(Reference reference) {
        if (reference == null) {
            return null;
        }
        if (reference.id() == null) {
            throw badRequest("A referenced person needs an id");
        }
        return reference.id();
    }

    private static List<Long> idsOf(List<Reference> references) {
        if (references == null) {
            return null;
        }
        return references.stream().filter(Objects::nonNull).map(PersonDto::idOf).toList();
    }

    private static ResponseStatusException badRequest(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
