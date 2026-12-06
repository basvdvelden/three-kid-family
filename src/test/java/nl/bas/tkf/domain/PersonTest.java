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
}
