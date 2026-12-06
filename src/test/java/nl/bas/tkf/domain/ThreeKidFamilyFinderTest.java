package nl.bas.tkf.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class ThreeKidFamilyFinderTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 7);
    private static final LocalDate A_CHILD = TODAY.minusYears(6);
    private static final LocalDate AN_ADULT = TODAY.minusYears(30);

    private final PersonStore store = new PersonStore();
    private final ThreeKidFamilyFinder finder = new ThreeKidFamilyFinder(
            store, Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC));

    @Test
    void findsNobodyWhenNobodyIsStored() {
        assertThat(finder.findMatchingPeople()).isEmpty();
    }

    @Test
    void findsBothPartnersOfAFamilyWithThreeChildrenOfWhomOneIsUnder18() {
        postPartners(1L, 2L, 11L, 12L, 13L);
        postChild(11L, A_CHILD, 1L, 2L);
        postChild(12L, AN_ADULT, 1L, 2L);
        postChild(13L, AN_ADULT, 1L, 2L);

        assertThat(finder.findMatchingPeople()).extracting(Person::id).containsExactly(1L, 2L);
    }

    @Test
    void findsEverythingWeKnowAboutTheMatchingPeople() {
        store.save(new Person(1L, "Ada", AN_ADULT, null, null, 2L, List.of(11L, 12L, 13L)));
        postChild(11L, A_CHILD, 1L, 2L);
        postChild(12L, AN_ADULT, 1L, 2L);
        postChild(13L, AN_ADULT, 1L, 2L);

        Person ada = finder.findMatchingPeople().getFirst();

        assertThat(ada).isEqualTo(new Person(1L, "Ada", AN_ADULT, null, null, 2L, List.of(11L, 12L, 13L)));
    }

    @Test
    void findsOnlyThePartnerWhoHasExactlyThreeChildren() {
        postPartners(1L, 2L, 11L, 12L, 13L);
        postChild(11L, A_CHILD, 1L, 2L);
        postChild(12L, AN_ADULT, 1L, 2L);
        postChild(13L, AN_ADULT, 1L, 2L);
        postChild(14L, AN_ADULT, 2L, null);

        assertThat(finder.findMatchingPeople()).extracting(Person::id).containsExactly(1L);
    }

    @Test
    void findsNobodyWithoutAPartner() {
        store.save(new Person(1L, null, null, null, null, null, List.of(11L, 12L, 13L)));
        postChild(11L, A_CHILD, 1L, 2L);
        postChild(12L, AN_ADULT, 1L, 2L);
        postChild(13L, AN_ADULT, 1L, 2L);

        assertThat(finder.findMatchingPeople()).isEmpty();
    }

    @Test
    void findsNobodyWithTwoChildren() {
        postPartners(1L, 2L, 11L, 12L);
        postChild(11L, A_CHILD, 1L, 2L);
        postChild(12L, A_CHILD, 1L, 2L);

        assertThat(finder.findMatchingPeople()).isEmpty();
    }

    @Test
    void findsNobodyWithFourChildren() {
        postPartners(1L, 2L, 11L, 12L, 13L, 14L);
        postChild(11L, A_CHILD, 1L, 2L);
        postChild(12L, A_CHILD, 1L, 2L);
        postChild(13L, A_CHILD, 1L, 2L);
        postChild(14L, A_CHILD, 1L, 2L);

        assertThat(finder.findMatchingPeople()).isEmpty();
    }

    @Test
    void findsNobodyWhenAChildDoesNotHaveThePartnerAsParent() {
        postChild(11L, A_CHILD, 1L, 2L);
        postChild(12L, A_CHILD, 1L, 2L);
        postChild(13L, A_CHILD, 99L, null);
        store.save(new Person(1L, null, null, null, null, 2L, List.of(11L, 12L, 13L)));

        assertThat(store.find(13L).orElseThrow().parentIds()).containsExactly(99L, 1L);
        assertThat(finder.findMatchingPeople()).isEmpty();
    }

    @Test
    void findsNobodyWhenAllChildrenAreAdults() {
        postPartners(1L, 2L, 11L, 12L, 13L);
        postChild(11L, AN_ADULT, 1L, 2L);
        postChild(12L, AN_ADULT, 1L, 2L);
        postChild(13L, TODAY.minusYears(18), 1L, 2L);

        assertThat(finder.findMatchingPeople()).isEmpty();
    }

    @Test
    void findsNobodyWhileNoBirthDateIsKnown() {
        postPartners(1L, 2L, 11L, 12L, 13L);

        assertThat(finder.findMatchingPeople()).isEmpty();
    }

    @Test
    void findsTheFamilyAsSoonAsTheBirthDateOfAChildUnder18ArrivesAndNotAfterItChangesToAnAdult() {
        postPartners(1L, 2L, 11L, 12L, 13L);
        assertThat(finder.findMatchingPeople()).isEmpty();

        postChild(11L, A_CHILD, 1L, 2L);
        assertThat(finder.findMatchingPeople()).extracting(Person::id).containsExactly(1L, 2L);

        postChild(11L, AN_ADULT, null, null);
        assertThat(finder.findMatchingPeople()).isEmpty();
    }

    /** Both partners name each other and the same three children. */
    private void postPartners(long id, long partnerId, long... childIds) {
        List<Long> children = Arrays.stream(childIds).boxed().toList();
        store.save(new Person(id, null, null, null, null, partnerId, children));
        store.save(new Person(partnerId, null, null, null, null, id, children));
    }

    private void postChild(long id, LocalDate birthDate, Long parent1Id, Long parent2Id) {
        store.save(new Person(id, null, birthDate, parent1Id, parent2Id, null, null));
    }
}
