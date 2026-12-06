package nl.bas.tkf;

import static nl.bas.tkf.PersonJson.person;

import java.time.LocalDate;
import java.util.List;

/**
 * Two partners with three children, of whom only the first is under 18, who all name the same parents.
 * Birth dates are years away from the 18th birthday: the boundary is tested in the unit tests.
 */
final class Family {

    static final LocalDate A_CHILD = LocalDate.now().minusYears(5);
    static final LocalDate AN_ADULT = LocalDate.now().minusYears(35);

    final PersonJson parent1;
    final PersonJson parent2;
    final PersonJson youngChild;
    final PersonJson olderChild;
    final PersonJson oldestChild;

    /** The people get the ids base + 1 and 2 for the parents and base + 11, 12 and 13 for the children. */
    Family(long base) {
        long[] children = {base + 11, base + 12, base + 13};
        parent1 = person(base + 1).named("Ada").bornOn(AN_ADULT)
                .withPartner(base + 2).withChildren(children);
        parent2 = person(base + 2).named("Ben").bornOn(AN_ADULT)
                .withPartner(base + 1).withChildren(children);
        youngChild = person(base + 11).named("Cleo").bornOn(A_CHILD).withParents(base + 1, base + 2);
        olderChild = person(base + 12).named("Dan").bornOn(AN_ADULT).withParents(base + 1, base + 2);
        oldestChild = person(base + 13).named("Eli").bornOn(AN_ADULT).withParents(base + 1, base + 2);
    }

    List<PersonJson> all() {
        return List.of(parent1, parent2, youngChild, olderChild, oldestChild);
    }
}
