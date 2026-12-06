package nl.bas.tkf.controller;

import java.util.List;
import java.util.Objects;
import nl.bas.tkf.domain.IntegrityViolationException;
import nl.bas.tkf.domain.PersonStore;
import nl.bas.tkf.domain.ThreeKidFamilyFinder;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/people")
public class PersonController {

    /** Not a standard status, but the one the challenge asks for when nobody matches. */
    private static final int NO_RESPONSE = 444;

    private final PersonStore store;
    private final ThreeKidFamilyFinder finder;

    public PersonController(PersonStore store, ThreeKidFamilyFinder finder) {
        this.store = store;
        this.finder = finder;
    }

    /**
     * Stores the posted person and replies with everyone who now matches the three-kid family pattern:
     * 200 with those people, or 444 if nobody matches.
     */
    @PostMapping
    public ResponseEntity<List<PersonDto>> post(@RequestBody PersonDto person) {
        store.save(person.toPerson());

        List<PersonDto> matchingPeople = finder.findMatchingPeople().stream()
                .map(PersonDto::from)
                .toList();
        if (matchingPeople.isEmpty()) {
            return ResponseEntity.status(NO_RESPONSE).build();
        }
        return ResponseEntity.ok(matchingPeople);
    }

    /**
     * Deletes the people with the given ids and remembers the ids forever: from now on a post of such a person,
     * or a reference to such a person, is ignored. Replies with 204, also for ids of people we never received.
     */
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@RequestBody List<Long> ids) {
        if (ids.stream().anyMatch(Objects::isNull)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An id to delete cannot be null");
        }
        store.delete(ids);
    }

    @ExceptionHandler(IntegrityViolationException.class)
    public ProblemDetail rejectContradiction(IntegrityViolationException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    }
}
