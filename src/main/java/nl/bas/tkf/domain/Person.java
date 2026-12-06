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

    /**
     * Merges a newer post of this same person into what we already know.
     * Fields that are present in the update replace the old value; missing or null fields keep it.
     * An empty list of children counts as missing, so children can be replaced but never cleared.
     */
    public Person mergedWith(Person update) {
        if (!id.equals(update.id)) {
            throw new IllegalArgumentException("Cannot merge person " + update.id + " into person " + id);
        }
        return new Person(
                id,
                newerOrOlder(update.name, name),
                newerOrOlder(update.birthDate, birthDate),
                newerOrOlder(update.parent1, parent1),
                newerOrOlder(update.parent2, parent2),
                newerOrOlder(update.partner, partner),
                update.children.isEmpty() ? children : update.children);
    }

    public boolean hasPartner(Long personId) {
        return partner != null && partner.id().equals(personId);
    }

    private static <T> T newerOrOlder(T newer, T older) {
        return newer != null ? newer : older;
    }
}
