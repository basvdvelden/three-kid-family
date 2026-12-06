package nl.bas.tkf.domain;

import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * A person as we know it. Only the id is always known; everything else may be missing (yet).
 * Related people are referred to by id only, because they may not have been received yet.
 */
public record Person(
        long id,
        String name,
        LocalDate birthDate,
        Long parent1Id,
        Long parent2Id,
        Long partnerId,
        List<Long> childIds) {

    public Person {
        // Never null, never duplicated: listing the same child twice must not count as two children.
        childIds = childIds == null ? List.of() : List.copyOf(new LinkedHashSet<>(childIds));
    }

    /**
     * Merges a newer post of this same person into what we already know.
     * Fields that are present in the update replace the old value; missing or null fields keep it.
     * An empty list of children counts as missing, so children can be replaced but never cleared.
     */
    public Person mergedWith(Person update) {
        if (id != update.id) {
            throw new IllegalArgumentException("Cannot merge person " + update.id + " into person " + id);
        }
        return new Person(
                id,
                newerOrOlder(update.name, name),
                newerOrOlder(update.birthDate, birthDate),
                newerOrOlder(update.parent1Id, parent1Id),
                newerOrOlder(update.parent2Id, parent2Id),
                newerOrOlder(update.partnerId, partnerId),
                update.childIds.isEmpty() ? childIds : update.childIds);
    }

    public boolean hasPartner(long personId) {
        return partnerId != null && partnerId == personId;
    }

    public boolean hasChild(long personId) {
        return childIds.contains(personId);
    }

    /**
     * The ids of the known parents, in the order parent1, parent2.
     */
    public Set<Long> parentIds() {
        Set<Long> parentIds = new LinkedHashSet<>();
        if (parent1Id != null) {
            parentIds.add(parent1Id);
        }
        if (parent2Id != null) {
            parentIds.add(parent2Id);
        }
        return parentIds;
    }

    private static <T> T newerOrOlder(T newer, T older) {
        return newer != null ? newer : older;
    }
}
