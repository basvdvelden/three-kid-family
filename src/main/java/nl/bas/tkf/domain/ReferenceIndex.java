package nl.bas.tkf.domain;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Answers "who refers to this person in this way?" for one kind of reference, for instance
 * "who lists this person as a child?". It is not thread-safe: the store only uses it while holding its lock.
 */
final class ReferenceIndex {

    private final Map<Long, Set<Long>> referrerIdsByReferencedId = new HashMap<>();

    void add(long referencedId, long referrerId) {
        referrerIdsByReferencedId.computeIfAbsent(referencedId, id -> new LinkedHashSet<>()).add(referrerId);
    }

    void remove(long referencedId, long referrerId) {
        Set<Long> referrerIds = referrerIdsByReferencedId.get(referencedId);
        referrerIds.remove(referrerId);
        if (referrerIds.isEmpty()) {
            referrerIdsByReferencedId.remove(referencedId);
        }
    }

    /**
     * The ids of everyone who refers to the person, in the order they started to. This is the set
     * that is kept up to date, so use it before the next change of the index.
     */
    Set<Long> referrerIds(long referencedId) {
        return referrerIdsByReferencedId.getOrDefault(referencedId, Set.of());
    }
}
