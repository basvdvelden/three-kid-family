package nl.bas.tkf.domain;

import java.time.LocalDate;
import java.util.ArrayList;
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

    private static final int ADULT_AGE = 18;

    public Person {
        // Never null, never duplicated: listing the same child twice must not count as two children.
        childIds = childIds == null ? List.of() : List.copyOf(new LinkedHashSet<>(childIds));
    }

    /**
     * A person we only know by id, because someone else refers to them.
     * Posting the person itself later merges into the placeholder.
     */
    public static Person placeholder(long id) {
        return new Person(id, null, null, null, null, null, null);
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

    /**
     * Fills in the partner if we do not know one yet; never replaces a known partner.
     */
    public Person withPartnerIfMissing(long personId) {
        if (partnerId != null) {
            return this;
        }
        return new Person(id, name, birthDate, parent1Id, parent2Id, personId, childIds);
    }

    /**
     * Fills in a parent if there is a free parent slot; never replaces a known parent.
     */
    public Person withParentIfRoom(long personId) {
        if (parentIds().contains(personId)) {
            return this;
        }
        if (parent1Id == null) {
            return new Person(id, name, birthDate, personId, parent2Id, partnerId, childIds);
        }
        if (parent2Id == null) {
            return new Person(id, name, birthDate, parent1Id, personId, partnerId, childIds);
        }
        return this;
    }

    /**
     * Adds a child unless it is listed already.
     */
    public Person withChild(long personId) {
        if (hasChild(personId)) {
            return this;
        }
        List<Long> children = new ArrayList<>(childIds);
        children.add(personId);
        return new Person(id, name, birthDate, parent1Id, parent2Id, partnerId, children);
    }

    /**
     * Whether this person has not had their 18th birthday yet on the given day.
     * Without a birth date we cannot tell, so then the answer is no. No other sanity checks:
     * a birth date in the future simply counts as under 18.
     */
    public boolean isUnder18(LocalDate today) {
        return birthDate != null && birthDate.plusYears(ADULT_AGE).isAfter(today);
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
