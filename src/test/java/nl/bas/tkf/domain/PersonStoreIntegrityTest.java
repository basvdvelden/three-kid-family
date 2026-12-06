package nl.bas.tkf.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class PersonStoreIntegrityTest {

    private final PersonStore store = new PersonStore();

    @Test
    void partnersThatNameEachOtherAreAccepted() {
        store.save(personWithPartner(1L, 2L));

        store.save(personWithPartner(2L, 1L));

        assertThat(store.find(1L)).isPresent();
        assertThat(store.find(2L)).isPresent();
    }

    @Test
    void aPartnerWeHaveNotSeenYetIsAccepted() {
        store.save(personWithPartner(1L, 2L));

        assertThat(store.find(1L)).isPresent();
    }

    @Test
    void aPartnerWhoDoesNotNameAPartnerYetIsAccepted() {
        store.save(personWithPartner(2L, null));

        store.save(personWithPartner(1L, 2L));

        assertThat(store.find(1L)).isPresent();
    }

    @Test
    void rejectsNamingAPartnerWhoNamesSomeoneElse() {
        store.save(personWithPartner(2L, 3L));

        assertThatThrownBy(() -> store.save(personWithPartner(1L, 2L)))
                .isInstanceOf(IntegrityViolationException.class)
                .hasMessage("Person 1 cannot have partner 2: person 2 already has partner 3");
        assertThat(store.find(1L)).isEmpty();
    }

    @Test
    void rejectsNamingADifferentPartnerThanTheOneWhoNamesUs() {
        store.save(personWithPartner(2L, 1L));

        assertThatThrownBy(() -> store.save(personWithPartner(1L, 3L)))
                .isInstanceOf(IntegrityViolationException.class)
                .hasMessage("Person 1 cannot have partner 3: person 2 already has partner 1");
        assertThat(store.find(1L)).isEmpty();
    }

    @Test
    void acceptsNamingTheSamePartnerAsTheOneWhoNamesUs() {
        store.save(personWithPartner(2L, 1L));

        store.save(personWithPartner(1L, 2L));

        assertThat(store.find(1L)).isPresent();
    }

    @Test
    void acceptsNoPartnerAtAllWhenSomeoneNamesUs() {
        store.save(personWithPartner(2L, 1L));

        store.save(personWithPartner(1L, null));

        assertThat(store.find(1L)).isPresent();
    }

    @Test
    void rejectsSwitchingToANewPartnerWhileTheOldPartnerStillNamesUs() {
        store.save(personWithPartner(1L, 2L));
        store.save(personWithPartner(2L, 1L));

        assertThatThrownBy(() -> store.save(personWithPartner(1L, 3L)))
                .isInstanceOf(IntegrityViolationException.class);
        assertThat(store.find(1L).orElseThrow().partner()).isEqualTo(new PersonReference(2L));
    }

    @Test
    void checksTheMergedPersonSoAMissingPartnerKeepsTheKnownPartner() {
        store.save(personWithPartner(1L, 2L));

        Person saved = store.save(new Person(1L, "Ada", null, null, null, null, List.of()));

        assertThat(saved.partner()).isEqualTo(new PersonReference(2L));
    }

    @Test
    void aChildWeHaveNotSeenYetIsAccepted() {
        store.save(personWithChildren(1L, 5L));

        assertThat(store.find(1L)).isPresent();
    }

    @Test
    void aChildWithoutParentsYetIsAccepted() {
        store.save(personWithParents(5L, null, null));

        store.save(personWithChildren(1L, 5L));

        assertThat(store.find(1L)).isPresent();
    }

    @Test
    void aChildWithOneOtherParentIsAccepted() {
        store.save(personWithParents(5L, 2L, null));

        store.save(personWithChildren(1L, 5L));

        assertThat(store.find(1L)).isPresent();
    }

    @Test
    void aChildWhoNamesUsAmongItsTwoParentsIsAccepted() {
        store.save(personWithParents(5L, 2L, 1L));

        store.save(personWithChildren(1L, 5L));

        assertThat(store.find(1L)).isPresent();
    }

    @Test
    void rejectsListingAChildWhoAlreadyHasTwoOtherParents() {
        store.save(personWithParents(5L, 2L, 3L));

        assertThatThrownBy(() -> store.save(personWithChildren(1L, 5L)))
                .isInstanceOf(IntegrityViolationException.class)
                .hasMessage("Person 1 cannot have child 5: person 5 already has parents [2, 3]");
        assertThat(store.find(1L)).isEmpty();
    }

    @Test
    void parentsWhoDoNotListUsYetAreAccepted() {
        store.save(personWithChildren(2L));

        store.save(personWithParents(5L, 2L, 3L));

        assertThat(store.find(5L)).isPresent();
    }

    @Test
    void oneParentIsAcceptedWhileSomeoneElseListsUsAsChild() {
        store.save(personWithChildren(1L, 5L));

        store.save(personWithParents(5L, 2L, null));

        assertThat(store.find(5L)).isPresent();
    }

    @Test
    void twoParentsAreAcceptedWhenOneOfThemListsUsAsChild() {
        store.save(personWithChildren(1L, 5L));

        store.save(personWithParents(5L, 1L, 2L));

        assertThat(store.find(5L)).isPresent();
    }

    @Test
    void rejectsTwoParentsWhenSomeoneElseListsUsAsChild() {
        store.save(personWithChildren(1L, 5L));

        assertThatThrownBy(() -> store.save(personWithParents(5L, 2L, 3L)))
                .isInstanceOf(IntegrityViolationException.class)
                .hasMessage("Person 5 cannot have parents [2, 3]: person 1 already lists them as a child");
        assertThat(store.find(5L)).isEmpty();
    }

    @Test
    void checksTheMergedParentsSoASecondParentCanStillBeRejectedLater() {
        store.save(personWithChildren(1L, 5L));
        store.save(personWithParents(5L, 2L, null));

        assertThatThrownBy(() -> store.save(personWithParents(5L, null, 3L)))
                .isInstanceOf(IntegrityViolationException.class);
        assertThat(store.find(5L).orElseThrow().parentIds()).containsExactly(2L);
    }

    private static Person personWithPartner(Long id, Long partnerId) {
        PersonReference partner = partnerId == null ? null : new PersonReference(partnerId);
        return new Person(id, null, null, null, null, partner, null);
    }

    private static Person personWithParents(Long id, Long parent1Id, Long parent2Id) {
        PersonReference parent1 = parent1Id == null ? null : new PersonReference(parent1Id);
        PersonReference parent2 = parent2Id == null ? null : new PersonReference(parent2Id);
        return new Person(id, null, null, parent1, parent2, null, null);
    }

    private static Person personWithChildren(Long id, Long... childIds) {
        List<PersonReference> children = Arrays.stream(childIds).map(PersonReference::new).toList();
        return new Person(id, null, null, null, null, null, children);
    }
}
