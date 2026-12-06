package nl.bas.tkf.domain;

import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/**
 * A person as received and returned by the API.
 * Only the id is mandatory; everything else may be unknown (yet).
 */
public record Person(
        Long id,
        String name,
        LocalDate birthDate,
        PersonReference parent1,
        PersonReference parent2,
        PersonReference partner,
        List<PersonReference> children) {

    public Person {
        Objects.requireNonNull(id, "id is required");
        // Never null, never duplicated: listing the same child twice must not count as two children.
        children = children == null ? List.of() : List.copyOf(new LinkedHashSet<>(children));
    }
}
