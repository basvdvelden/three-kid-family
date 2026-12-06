package nl.bas.tkf.domain;

import java.util.Collection;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The ids of the people that were deleted. They are remembered forever: nobody with such an id is stored again,
 * and nobody keeps a reference to them. Safe to use from several threads.
 */
public class IgnoreList {

    private final Set<Long> ids = ConcurrentHashMap.newKeySet();

    public static IgnoreList inMemory() {
        return new IgnoreList();
    }

    private IgnoreList() {
    }

    public boolean contains(long id) {
        return ids.contains(id);
    }

    public void add(Collection<Long> idsToIgnore) {
        ids.addAll(idsToIgnore);
    }
}
