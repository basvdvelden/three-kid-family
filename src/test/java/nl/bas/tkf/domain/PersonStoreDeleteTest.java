package nl.bas.tkf.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PersonStoreDeleteTest {

    private final IgnoreList ignoreList = IgnoreList.inMemory();
    private final PersonStore store = new PersonStore(ignoreList);

    @Test
    void forgetsADeletedPerson() {
        store.save(new Person(1L, "Ada", null, null, null, null, null));

        store.delete(List.of(1L));

        assertThat(store.find(1L)).isEmpty();
        assertThat(store.findAll()).isEmpty();
    }

    @Test
    void ignoresADeletedPersonWhoIsPostedAgain() {
        store.save(new Person(1L, "Ada", null, null, null, null, null));
        store.delete(List.of(1L));

        assertThat(store.save(new Person(1L, "Ada again", null, null, null, null, null))).isEmpty();

        assertThat(store.find(1L)).isEmpty();
    }

    @Test
    void ignoresAPersonWhoWasNeverStoredWhenHeIsDeletedBeforeHeIsPosted() {
        store.delete(List.of(404L));

        assertThat(store.save(new Person(404L, null, null, null, null, null, null))).isEmpty();

        assertThat(store.findAll()).isEmpty();
    }

    @Test
    void deletesSeveralPeopleAtOnceAndLeavesTheOthers() {
        store.save(new Person(1L, null, null, null, null, null, null));
        store.save(new Person(2L, null, null, null, null, null, null));
        store.save(new Person(3L, null, null, null, null, null, null));

        store.delete(List.of(1L, 3L, 1L));

        assertThat(store.findAll()).extracting(Person::id).containsExactly(2L);
    }

    @Test
    void deletingAPersonTwiceIsFine() {
        store.save(new Person(1L, null, null, null, null, null, null));

        store.delete(List.of(1L));
        store.delete(List.of(1L));

        assertThat(store.find(1L)).isEmpty();
    }

    @Test
    void doesNotStoreAPlaceholderForAReferenceToADeletedPerson() {
        store.delete(List.of(2L, 5L, 9L));

        Person saved = store.save(new Person(1L, null, null, 9L, null, 2L, List.of(5L))).orElseThrow();

        assertThat(saved).isEqualTo(Person.placeholder(1L));
        assertThat(store.findAll()).extracting(Person::id).containsExactly(1L);
    }

    @Test
    void keepsTheOtherReferencesOfAPostThatAlsoRefersToADeletedPerson() {
        store.delete(List.of(6L));

        Person saved = store.save(new Person(1L, null, null, 8L, null, 2L, List.of(5L, 6L, 7L))).orElseThrow();

        assertThat(saved).isEqualTo(new Person(1L, null, null, 8L, null, 2L, List.of(5L, 7L)));
        assertThat(store.find(6L)).isEmpty();
        assertThat(store.find(5L)).isPresent();
    }

    @Test
    void ignoresAListOfChildrenThatOnlyHasDeletedPeopleInItWhenMerging() {
        store.save(new Person(1L, null, null, null, null, null, List.of(5L)));
        store.delete(List.of(6L));

        Person saved = store.save(new Person(1L, null, null, null, null, null, List.of(6L))).orElseThrow();

        assertThat(saved.childIds()).containsExactly(5L);
    }

    @Test
    void removesADeletedPartnerFromTheStoredPersonWhoNamedThem() {
        store.save(new Person(1L, null, null, null, null, 2L, null));

        store.delete(List.of(2L));

        assertThat(store.find(1L).orElseThrow().partnerId()).isNull();
        assertThat(store.find(2L)).isEmpty();
    }

    @Test
    void removesADeletedChildFromBothParentsWhoListedThem() {
        store.save(new Person(1L, null, null, null, null, 2L, List.of(5L, 6L)));
        store.save(new Person(2L, null, null, null, null, 1L, List.of(5L, 6L)));

        store.delete(List.of(5L));

        assertThat(store.find(1L).orElseThrow().childIds()).containsExactly(6L);
        assertThat(store.find(2L).orElseThrow().childIds()).containsExactly(6L);
        assertThat(store.findListingAsChild(5L)).isEmpty();
    }

    @Test
    void removesADeletedParentFromTheirChildren() {
        store.save(new Person(1L, null, null, null, null, null, List.of(5L)));
        store.save(new Person(5L, null, null, 1L, 2L, null, null));

        store.delete(List.of(1L));

        assertThat(store.find(5L).orElseThrow().parentIds()).containsExactly(2L);
        assertThat(store.findNamingAsParent(1L)).isEmpty();
    }

    @Test
    void removesADeletedParentFromAChildWhoNamesThemEvenThoughTheParentNoLongerListsTheChild() {
        store.save(new Person(5L, null, null, 1L, null, null, null));
        store.save(new Person(1L, null, null, null, null, null, List.of(6L))); // replaces the list with 5 in it
        assertThat(store.find(1L).orElseThrow().hasChild(5L)).isFalse();

        store.delete(List.of(1L));

        assertThat(store.find(5L).orElseThrow().parentIds()).isEmpty();
    }

    @Test
    void givesAChildWhoLostAParentRoomForANewOne() {
        store.save(new Person(5L, null, null, 1L, 2L, null, null));
        store.delete(List.of(1L));

        store.save(new Person(3L, null, null, null, null, null, List.of(5L)));

        assertThat(store.find(5L).orElseThrow().parentIds()).containsExactlyInAnyOrder(2L, 3L);
    }

    @Test
    void doesNotLeaveAnythingBehindWhenPeopleWhoReferToEachOtherAreDeletedTogether() {
        store.save(new Person(1L, null, null, null, null, 2L, List.of(5L)));
        store.save(new Person(2L, null, null, null, null, 1L, List.of(5L)));

        store.delete(List.of(1L, 2L));

        assertThat(store.find(5L).orElseThrow()).isEqualTo(Person.placeholder(5L));
        assertThat(store.findAll()).extracting(Person::id).containsExactly(5L);
    }

    @Test
    void tellsTheListenersWhichPeopleWereRemovedAndWhichOnesLostAReference() {
        store.save(new Person(1L, null, null, null, null, 2L, List.of(5L)));
        store.save(new Person(5L, null, null, 1L, null, null, null));
        List<Set<Long>> notifications = new ArrayList<>();
        store.onChange(changedIds -> notifications.add(Set.copyOf(changedIds)));

        store.delete(List.of(1L));

        assertThat(notifications).containsExactly(Set.of(1L, 2L, 5L));
    }

    @Test
    void doesNotTellTheListenersWhenNobodyWasStored() {
        List<Set<Long>> notifications = new ArrayList<>();
        store.onChange(changedIds -> notifications.add(Set.copyOf(changedIds)));

        store.delete(List.of(404L));

        assertThat(notifications).isEmpty();
    }

    @Test
    void doesNotTellTheListenersAboutAnIgnoredPost() {
        store.delete(List.of(1L));
        List<Set<Long>> notifications = new ArrayList<>();
        store.onChange(changedIds -> notifications.add(Set.copyOf(changedIds)));

        store.save(new Person(1L, null, null, null, null, null, null));

        assertThat(notifications).isEmpty();
    }

    @Test
    void stopsFindingAFamilyWhenOneOfTheChildrenIsDeleted() {
        ThreeKidFamilyFinder finder = aFinderForAFamilyWithAChildUnder18();
        assertThat(finder.findMatchingPeople()).extracting(Person::id).containsExactly(1L, 2L);

        store.delete(List.of(13L));

        assertThat(finder.findMatchingPeople()).isEmpty();
    }

    @Test
    void stopsFindingTheOtherPartnerWhenAPartnerIsDeleted() {
        ThreeKidFamilyFinder finder = aFinderForAFamilyWithAChildUnder18();

        store.delete(List.of(2L));

        assertThat(finder.findMatchingPeople()).isEmpty();
    }

    @Test
    void stopsFindingAFamilyWhenTheOnlyChildUnder18IsDeleted() {
        ThreeKidFamilyFinder finder = aFinderForAFamilyWithAChildUnder18();

        store.delete(List.of(11L));

        assertThat(finder.findMatchingPeople()).isEmpty();
    }

    @Test
    void doesNotFindAFamilyAgainWhenADeletedChildIsPostedAgain() {
        ThreeKidFamilyFinder finder = aFinderForAFamilyWithAChildUnder18();
        store.delete(List.of(11L));

        store.save(new Person(11L, null, LocalDate.now().minusYears(5), 1L, 2L, null, null));
        store.save(new Person(1L, null, null, null, null, 2L, List.of(11L, 12L, 13L)));

        assertThat(finder.findMatchingPeople()).isEmpty();
    }

    private ThreeKidFamilyFinder aFinderForAFamilyWithAChildUnder18() {
        ThreeKidFamilyFinder finder = new ThreeKidFamilyFinder(store, Clock.systemDefaultZone());
        LocalDate adult = LocalDate.now(ZoneOffset.UTC).minusYears(30);
        store.save(new Person(1L, null, null, null, null, 2L, List.of(11L, 12L, 13L)));
        store.save(new Person(2L, null, null, null, null, 1L, List.of(11L, 12L, 13L)));
        store.save(new Person(11L, null, LocalDate.now().minusYears(5), 1L, 2L, null, null));
        store.save(new Person(12L, null, adult, 1L, 2L, null, null));
        store.save(new Person(13L, null, adult, 1L, 2L, null, null));
        return finder;
    }
}
