package nl.bas.tkf.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class PersonTest {

    @Test
    void aMissingListOfChildrenIsEmpty() {
        Person person = new Person(1L, null, null, null, null, null, null);

        assertThat(person.childIds()).isEmpty();
    }

    @Test
    void listingTheSameChildTwiceCountsAsOneChild() {
        Person person = new Person(1L, null, null, null, null, null, List.of(7L, 7L));

        assertThat(person.childIds()).containsExactly(7L);
    }

    @Test
    void rejectsNullChildren() {
        List<Long> childIds = Arrays.asList(7L, null);

        assertThatThrownBy(() -> new Person(1L, null, null, null, null, null, childIds))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void aPlaceholderOnlyKnowsItsId() {
        assertThat(Person.placeholder(7L)).isEqualTo(new Person(7L, null, null, null, null, null, null));
    }

    @Test
    void fillsInAMissingPartnerButNeverReplacesOne() {
        Person single = Person.placeholder(1L);
        Person partnered = new Person(1L, null, null, null, null, 4L, null);

        assertThat(single.withPartnerIfMissing(9L).partnerId()).isEqualTo(9L);
        assertThat(partnered.withPartnerIfMissing(9L).partnerId()).isEqualTo(4L);
    }

    @Test
    void fillsInParentsIntoFreeSlotsButNeverReplacesOne() {
        Person person = Person.placeholder(1L);

        Person withOneParent = person.withParentIfRoom(2L);
        Person withTwoParents = withOneParent.withParentIfRoom(3L);

        assertThat(withOneParent.parentIds()).containsExactly(2L);
        assertThat(withTwoParents.parentIds()).containsExactly(2L, 3L);
        assertThat(withTwoParents.withParentIfRoom(4L)).isEqualTo(withTwoParents);
    }

    @Test
    void fillsInAParentIntoTheFreeSlotWhicheverSlotThatIs() {
        Person onlyParent2 = new Person(1L, null, null, null, 3L, null, null);

        Person filledIn = onlyParent2.withParentIfRoom(2L);

        assertThat(filledIn.parent1Id()).isEqualTo(2L);
        assertThat(filledIn.parent2Id()).isEqualTo(3L);
    }

    @Test
    void doesNotAddAParentThatIsAlreadyOne() {
        Person person = new Person(1L, null, null, 2L, null, null, null);

        assertThat(person.withParentIfRoom(2L)).isEqualTo(person);
    }

    @Test
    void addsAChildOnlyOnce() {
        Person person = new Person(1L, null, null, null, null, null, List.of(5L));

        assertThat(person.withChild(6L).childIds()).containsExactly(5L, 6L);
        assertThat(person.withChild(5L)).isEqualTo(person);
    }

    @Test
    void isUnder18UntilTheDayOfTheEighteenthBirthday() {
        LocalDate today = LocalDate.of(2026, 12, 7);

        assertThat(bornOn(today.minusYears(10)).isUnder18(today)).isTrue();
        assertThat(bornOn(today.minusYears(18).plusDays(1)).isUnder18(today)).isTrue();
        assertThat(bornOn(today.minusYears(18)).isUnder18(today)).isFalse();
        assertThat(bornOn(today.minusYears(18).minusDays(1)).isUnder18(today)).isFalse();
        assertThat(bornOn(today.minusYears(40)).isUnder18(today)).isFalse();
    }

    @Test
    void isNotUnder18WithoutABirthDate() {
        assertThat(Person.placeholder(1L).isUnder18(LocalDate.of(2026, 12, 7))).isFalse();
    }

    @Test
    void aBirthDateInTheFutureCountsAsUnder18() {
        LocalDate today = LocalDate.of(2026, 12, 7);

        assertThat(bornOn(today.plusYears(1)).isUnder18(today)).isTrue();
    }

    @Test
    void dropsAPartnerAParentAndAChildWhoAreToBeRemovedAndKeepsTheRest() {
        Person person = new Person(1L, "Ada", LocalDate.of(1815, 12, 10), 2L, 3L, 4L, List.of(5L, 6L, 7L));

        Person withoutThem = person.withoutReferencesTo(id -> id == 3L || id == 4L || id == 6L);

        assertThat(withoutThem).isEqualTo(
                new Person(1L, "Ada", LocalDate.of(1815, 12, 10), 2L, null, null, List.of(5L, 7L)));
    }

    @Test
    void dropsTheFirstParentWithoutMovingTheSecondOne() {
        Person person = new Person(1L, null, null, 2L, 3L, null, null);

        assertThat(person.withoutReferencesTo(id -> id == 2L).parent2Id()).isEqualTo(3L);
        assertThat(person.withoutReferencesTo(id -> id == 2L).parent1Id()).isNull();
    }

    @Test
    void isTheSamePersonWhenItRefersToNobodyWhoIsToBeRemoved() {
        Person person = new Person(1L, "Ada", null, 2L, null, 4L, List.of(5L));

        assertThat(person.withoutReferencesTo(id -> id == 99L)).isSameAs(person);
        assertThat(Person.placeholder(1L).withoutReferencesTo(id -> true)).isEqualTo(Person.placeholder(1L));
    }

    @Test
    void doesNotRemoveThePersonItself() {
        Person person = new Person(1L, null, null, null, null, null, null);

        assertThat(person.withoutReferencesTo(id -> id == 1L).id()).isEqualTo(1L);
    }

    @Test
    void knowsItsPartnerChildrenAndParents() {
        Person person = new Person(1L, null, null, 2L, 3L, 4L, List.of(5L, 6L));

        assertThat(person.hasPartner(4L)).isTrue();
        assertThat(person.hasPartner(5L)).isFalse();
        assertThat(person.hasChild(6L)).isTrue();
        assertThat(person.hasChild(4L)).isFalse();
        assertThat(person.parentIds()).containsExactly(2L, 3L);
    }

    @Test
    void knowsNothingAboutRelationsThatAreMissing() {
        Person person = new Person(1L, null, null, null, 3L, null, null);

        assertThat(person.hasPartner(4L)).isFalse();
        assertThat(person.hasChild(5L)).isFalse();
        assertThat(person.parentIds()).containsExactly(3L);
    }

    @Test
    void mergingAnUpdateWithoutFieldsKeepsEverythingWeKnow() {
        Person known = new Person(1L, "Ada", LocalDate.of(1815, 12, 10), 2L, 3L, 4L, List.of(5L));

        Person merged = known.mergedWith(new Person(1L, null, null, null, null, null, null));

        assertThat(merged).isEqualTo(known);
    }

    @Test
    void mergingAnUpdateReplacesTheFieldsItContains() {
        Person known = new Person(1L, "Ada", LocalDate.of(1815, 12, 10), 2L, 3L, 4L, List.of(5L));
        Person update = new Person(1L, "Ada King", LocalDate.of(1816, 1, 1), 20L, 30L, 40L, List.of(50L, 60L));

        assertThat(known.mergedWith(update)).isEqualTo(update);
    }

    @Test
    void mergingFillsInFieldsThatWereUnknownSoFar() {
        Person known = new Person(1L, "Ada", null, null, null, null, null);
        Person update = new Person(1L, null, LocalDate.of(1815, 12, 10), null, null, 4L, null);

        Person merged = known.mergedWith(update);

        assertThat(merged.name()).isEqualTo("Ada");
        assertThat(merged.birthDate()).isEqualTo(LocalDate.of(1815, 12, 10));
        assertThat(merged.partnerId()).isEqualTo(4L);
    }

    @Test
    void mergingAnEmptyListOfChildrenKeepsTheKnownChildren() {
        Person known = new Person(1L, null, null, null, null, null, List.of(5L));

        Person merged = known.mergedWith(new Person(1L, null, null, null, null, null, List.of()));

        assertThat(merged.childIds()).containsExactly(5L);
    }

    @Test
    void cannotMergeADifferentPerson() {
        Person known = new Person(1L, null, null, null, null, null, null);
        Person other = new Person(2L, null, null, null, null, null, null);

        assertThatThrownBy(() -> known.mergedWith(other)).isInstanceOf(IllegalArgumentException.class);
    }

    private static Person bornOn(LocalDate birthDate) {
        return new Person(1L, null, birthDate, null, null, null, null);
    }
}
