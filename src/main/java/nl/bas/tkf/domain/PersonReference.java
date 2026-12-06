package nl.bas.tkf.domain;

import java.util.Objects;

/**
 * Points at a person by id, as in {@code { "id": 99 }}.
 * The referenced person may not have been received yet, so only the id is known.
 */
public record PersonReference(Long id) {

    public PersonReference {
        Objects.requireNonNull(id, "id is required");
    }
}
