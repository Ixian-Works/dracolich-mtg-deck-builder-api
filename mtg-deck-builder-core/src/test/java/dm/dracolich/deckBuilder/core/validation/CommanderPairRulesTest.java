package dm.dracolich.deckBuilder.core.validation;

import dm.dracolich.deckBuilder.data.entity.DeckCardEntity;
import dm.dracolich.deckBuilder.data.entity.DeckEntity;
import dm.dracolich.deckBuilder.dto.ValidationViolationDto;
import dm.dracolich.mtgLibrary.dto.CardDto;
import dm.dracolich.mtgLibrary.dto.enums.Format;
import dm.dracolich.mtgLibrary.dto.enums.Legality;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class CommanderPairRulesTest {

    private final Map<String, CardDto> library = new HashMap<>();

    /** A card as the library answers. {@code pairings} are separated by semicolons. */
    private CardDto card(String name, Boolean canBeCommander, String pairings) {
        CardDto card = new CardDto();
        card.setId("id " + name);
        card.setName(name);
        card.setCanBeCommander(canBeCommander);
        card.setPairings(pairings == null ? null : Set.of(pairings.isBlank() ? new String[0] : pairings.split(";")));
        card.setLegalities(Map.of(Format.COMMANDER, Legality.LEGAL));
        library.put(card.getId(), card);
        return card;
    }

    private List<ValidationViolationDto> check(Format format, String... names) {
        DeckEntity deck = DeckEntity.builder().commander(Arrays.stream(names)
                .map(name -> DeckCardEntity.builder().cardId("id " + name).name(name).build()).toList()).build();
        return CommanderPairRules.check(deck, format, LegalityRules.Library.of(library));
    }

    private List<String> broken(String... names) {
        return check(Format.COMMANDER, names).stream().map(ValidationViolationDto::rule).toList();
    }

    @ParameterizedTest(name = "{0} and {2}")
    @CsvSource({
            "Thrasios, partner, Tymna, partner",
            "Pir, partner_with:toothy, Toothy, partner_with:pir",
            "Pir, partner_with:toothy, Toothy // Grown Toothy, ''",
            "Ellie, partner_group:survivors, Joel, partner_group:survivors",
            "Will, friends_forever, Dustin, friends_forever",
            "The Tenth Doctor, doctor, Rose Tyler, doctors_companion"})
    void aPairTheCardsAllowInEitherOrder(String one, String ones, String other, String others) {
        card(one, true, ones);
        card(other, true, others);
        assertThat(broken(one, other)).isEmpty();
        assertThat(broken(other, one)).isEmpty();
    }

    @Test
    void aCommanderWithABackgroundInEitherOrder() {
        card("Wilson", true, "choose_a_background");
        card("Acolyte", false, "background");
        assertThat(broken("Wilson", "Acolyte")).isEmpty();
        assertThat(broken("Acolyte", "Wilson")).isEmpty();
    }

    @ParameterizedTest(name = "{0} and {2}")
    @CsvSource({
            "'Krenko, Mob Boss', '', 'Purphoros, God of the Forge', ''",
            "Krenko, '', Thrasios, partner",
            "Pir, partner_with:toothy, Thrasios, partner",
            "Pir, partner_with:toothy, Krenko, partner_with:somebody else",
            "Ellie, partner_group:survivors, Kratos, partner_group:father & son",
            "Will, friends_forever, Thrasios, partner",
            "Wilson, choose_a_background, Krenko, ''",
            "Rose Tyler, doctors_companion, Clara, doctors_companion",
            "The Tenth Doctor, doctor, The Fourth Doctor, doctor"})
    void twoCommandersTheCardsDoNotAllowTogether(String one, String ones, String other, String others) {
        card(one, true, ones);
        card(other, true, others);
        assertThat(check(Format.COMMANDER, one, other)).singleElement().satisfies(v -> {
            assertThat(v.rule()).isEqualTo("commander_pair");
            assertThat(v.message()).isEqualTo(one + " and " + other + " can't be commanders together");
        });
        assertThat(broken(other, one)).containsExactly("commander_pair");
    }

    @Test
    void aBackgroundNeedsACommanderThatChoosesOne() {
        card("Acolyte", false, "background");
        card("Cultist", false, "background");
        card("Krenko", true, "");
        assertThat(broken("Acolyte")).containsExactly("commander_not_allowed");
        assertThat(broken("Krenko", "Acolyte")).containsExactly("commander_pair");
        assertThat(broken("Acolyte", "Cultist")).containsExactly("commander_pair");
    }

    @Test
    void aCardIsNotItsOwnPartner() {
        card("Thrasios", true, "partner");
        assertThat(broken("Thrasios", "Thrasios")).containsExactly("commander_pair");
    }

    @Test
    void aCardThatCannotBeACommanderIsRefusedByNameAloneAndBesideAnother() {
        card("Goblin Guide", false, "");
        card("Krenko", true, "");
        assertThat(check(Format.COMMANDER, "Goblin Guide")).singleElement().satisfies(v -> {
            assertThat(v.rule()).isEqualTo("commander_not_allowed");
            assertThat(v.cardName()).isEqualTo("Goblin Guide");
        });
        assertThat(broken("Krenko", "Goblin Guide")).containsExactly("commander_not_allowed");
        assertThat(broken("Krenko")).isEmpty();
    }

    @Test
    void whatTheLibraryHasNoAnswerForBreaksNothing() {
        card("Krenko", true, "");
        card("Imported before", null, null);
        assertThat(broken("Imported before")).isEmpty();
        assertThat(broken("Krenko", "Imported before")).isEmpty();
        assertThat(broken("Krenko", "Not in the library")).isEmpty();
    }

    @Test
    void aBannedCommanderIsLeftToTheLegalityCheck() {
        card("Golos", false, "").setLegalities(Map.of(Format.COMMANDER, Legality.BANNED));
        card("Krenko", true, "");
        assertThat(broken("Golos")).isEmpty();
        assertThat(broken("Krenko", "Golos")).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = Format.class, mode = EnumSource.Mode.EXCLUDE, names = "COMMANDER")
    void onlyCommanderIsJudged(Format format) {
        card("Goblin Guide", false, "");
        assertThat(check(format, "Goblin Guide")).isEmpty();
    }
}
