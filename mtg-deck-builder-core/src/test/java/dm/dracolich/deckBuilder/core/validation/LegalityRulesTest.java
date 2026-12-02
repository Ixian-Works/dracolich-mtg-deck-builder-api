package dm.dracolich.deckBuilder.core.validation;

import dm.dracolich.deckBuilder.data.entity.DeckCardEntity;
import dm.dracolich.deckBuilder.data.entity.DeckEntity;
import dm.dracolich.deckBuilder.dto.UncheckedCardsDto;
import dm.dracolich.deckBuilder.dto.ValidationViolationDto;
import dm.dracolich.deckBuilder.dto.enums.CardCategory;
import dm.dracolich.deckBuilder.dto.enums.UncheckedReason;
import dm.dracolich.deckBuilder.dto.enums.ValidationSeverity;
import dm.dracolich.mtgLibrary.dto.CardDto;
import dm.dracolich.mtgLibrary.dto.enums.Format;
import dm.dracolich.mtgLibrary.dto.enums.Legality;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static dm.dracolich.deckBuilder.dto.enums.CardCategory.MAINBOARD;
import static dm.dracolich.deckBuilder.dto.enums.CardCategory.MAYBE_BOARD;
import static dm.dracolich.deckBuilder.dto.enums.CardCategory.SIDEBOARD;
import static org.assertj.core.api.Assertions.assertThat;

class LegalityRulesTest {

    private static final Set<CardCategory> WITH_SIDEBOARD = Set.of(MAINBOARD, SIDEBOARD);

    private final Map<String, CardDto> library = new HashMap<>();

    private DeckCardEntity card(String name, int count, CardCategory board, Map<Format, Legality> legalities) {
        CardDto dto = new CardDto();
        dto.setId(name);
        dto.setLegalities(legalities);
        library.put(name, dto);
        return DeckCardEntity.builder().cardId(name).name(name).count(count).cardCategory(board).build();
    }

    private List<ValidationViolationDto> check(Format format, DeckCardEntity... cards) {
        return LegalityRules.check(DeckEntity.builder().cards(List.of(cards)).build(), format, WITH_SIDEBOARD, LegalityRules.Library.of(library));
    }

    @Test
    void aLegalDeckHasNothingToSay() {
        assertThat(check(Format.MODERN, card("Shock", 4, MAINBOARD, Map.of(Format.MODERN, Legality.LEGAL)))).isEmpty();
    }

    @Test
    void aBannedCardAndOneNotInTheFormatAreNamed() {
        List<ValidationViolationDto> broken = check(Format.MODERN,
                card("Mox Opal", 1, MAINBOARD, Map.of(Format.MODERN, Legality.BANNED)),
                card("Force of Will", 1, SIDEBOARD, Map.of(Format.MODERN, Legality.NOT_LEGAL)));
        assertThat(broken).extracting(ValidationViolationDto::rule).containsExactly("banned", "not_legal");
        assertThat(broken).extracting(ValidationViolationDto::cardName).containsExactly("Mox Opal", "Force of Will");
        assertThat(broken).allMatch(v -> v.severity() == ValidationSeverity.ERROR);
    }

    @Test
    void oneCopyOfARestrictedCardAcrossTheMainDeckAndTheSideboard() {
        Map<Format, Legality> restricted = Map.of(Format.VINTAGE, Legality.RESTRICTED);
        assertThat(check(Format.VINTAGE, card("Sol Ring", 1, MAINBOARD, restricted))).isEmpty();
        assertThat(check(Format.VINTAGE, card("Sol Ring", 1, MAINBOARD, restricted), card("Sol Ring", 1, SIDEBOARD, restricted)))
                .singleElement().satisfies(v -> {
                    assertThat(v.rule()).isEqualTo("restricted");
                    assertThat(v.message()).contains("(got 2)");
                });
    }

    @Test
    void theMaybeBoardAndABoardTheFormatDoesNotHaveAreLeftOut() {
        DeckCardEntity maybe = card("a", 1, MAYBE_BOARD, Map.of(Format.COMMANDER, Legality.BANNED));
        DeckCardEntity side = card("b", 1, SIDEBOARD, Map.of(Format.COMMANDER, Legality.BANNED));
        DeckEntity deck = DeckEntity.builder().cards(List.of(maybe, side)).build();
        assertThat(LegalityRules.check(deck, Format.COMMANDER, Set.of(MAINBOARD), LegalityRules.Library.of(library))).isEmpty();
    }

    @Test
    void aBannedCommanderIsNamed() {
        DeckEntity deck = DeckEntity.builder()
                .commander(List.of(card("Leovold", 1, null, Map.of(Format.COMMANDER, Legality.BANNED)))).build();
        assertThat(LegalityRules.check(deck, Format.COMMANDER, Set.of(MAINBOARD), LegalityRules.Library.of(library)))
                .singleElement().satisfies(v -> assertThat(v.rule()).isEqualTo("banned"));
    }

    @Test
    void inDuelCommanderARestrictedCardIsBannedOnlyAsTheCommander() {
        Map<Format, Legality> restricted = Map.of(Format.DUEL, Legality.RESTRICTED);
        DeckEntity led = DeckEntity.builder().commander(List.of(card("Derevi", 1, null, restricted))).build();
        assertThat(LegalityRules.check(led, Format.DUEL, Set.of(MAINBOARD), LegalityRules.Library.of(library))).singleElement().satisfies(v -> {
            assertThat(v.rule()).isEqualTo("banned_as_commander");
            assertThat(v.message()).isEqualTo("Derevi is banned as a commander in Duel Commander");
            assertThat(v.severity()).isEqualTo(ValidationSeverity.ERROR);
        });
        assertThat(check(Format.DUEL, card("Derevi", 1, MAINBOARD, restricted))).isEmpty();
    }

    @Test
    void aPauperCommandersCommanderIsNotHeldToTheOtherCardsLegality() {
        DeckEntity deck = DeckEntity.builder()
                .commander(List.of(card("Drake", 1, null, Map.of(Format.PAUPER_COMMANDER, Legality.NOT_LEGAL)))).build();
        assertThat(LegalityRules.check(deck, Format.PAUPER_COMMANDER, Set.of(MAINBOARD), LegalityRules.Library.of(library))).isEmpty();
    }

    @Test
    void whatTheLibraryHasNoAnswerForIsOneWarningAndNeverIllegal() {
        DeckCardEntity shock = card("Shock", 4, MAINBOARD, Map.of());
        DeckCardEntity bolt = card("Bolt", 1, MAINBOARD, Map.of(Format.MODERN, Legality.LEGAL));
        DeckCardEntity noId = DeckCardEntity.builder().name("Old entry").cardCategory(MAINBOARD).build();
        assertThat(check(Format.MODERN, shock, bolt, noId)).singleElement().satisfies(v -> {
            assertThat(v.rule()).isEqualTo("legality_unknown");
            assertThat(v.severity()).isEqualTo(ValidationSeverity.WARNING);
            assertThat(v.message()).isEqualTo("The legality in Modern could not be checked for Shock, Old entry");
            assertThat(v.unchecked()).isEqualTo(new UncheckedCardsDto(false, 2, List.of("Shock", "Old entry"),
                    UncheckedReason.CARDS_HAVE_NO_DATA));
        });
    }

    @Test
    void aFormatNoCardHasALegalityInIsTheFormatsOwnReason() {
        DeckCardEntity shock = card("Shock", 4, MAINBOARD, Map.of(Format.MODERN, Legality.LEGAL));
        assertThat(check(Format.EXPLORER, shock)).singleElement().satisfies(v -> {
            assertThat(v.message()).isEqualTo("The cards' legality in Explorer could not be checked");
            assertThat(v.unchecked()).isEqualTo(
                    new UncheckedCardsDto(true, 1, List.of("Shock"), UncheckedReason.FORMAT_HAS_NO_DATA));
        });
    }

    @Test
    void aLibraryThatCouldNotBeReachedIsAReasonOfItsOwn() {
        DeckEntity deck = DeckEntity.builder().cards(List.of(card("Shock", 4, MAINBOARD, Map.of()))).build();
        assertThat(LegalityRules.check(deck, Format.MODERN, WITH_SIDEBOARD, LegalityRules.Library.unavailable()))
                .singleElement().satisfies(v -> assertThat(v.unchecked()).isEqualTo(
                        new UncheckedCardsDto(true, 1, List.of("Shock"), UncheckedReason.LIBRARY_UNAVAILABLE)));
    }
}
