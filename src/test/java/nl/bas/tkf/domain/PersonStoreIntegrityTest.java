package nl.bas.tkf.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

    private static Person personWithPartner(Long id, Long partnerId) {
        PersonReference partner = partnerId == null ? null : new PersonReference(partnerId);
        return new Person(id, null, null, null, null, partner, null);
    }
}
