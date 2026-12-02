package dm.dracolich.deckBuilder.core.validation;

import dm.dracolich.deckBuilder.data.entity.DeckCardEntity;
import dm.dracolich.deckBuilder.data.entity.DeckEntity;
import dm.dracolich.deckBuilder.dto.ValidationViolationDto;
import dm.dracolich.deckBuilder.dto.enums.CardCategory;
import dm.dracolich.mtgLibrary.dto.enums.Format;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.util.List;

import static dm.dracolich.deckBuilder.dto.enums.CardCategory.MAINBOARD;
import static dm.dracolich.deckBuilder.dto.enums.CardCategory.MAYBE_BOARD;
import static dm.dracolich.deckBuilder.dto.enums.CardCategory.SIDEBOARD;
import static org.assertj.core.api.Assertions.assertThat;

/** Every 60-card rule with a deck that passes and one that fails. A disabled test fails today when enabled. */
class SixtyCardFormatRuleSetTest {

    private static DeckCardEntity card(String name, int count, CardCategory board) {
        return DeckCardEntity.builder().cardId(name).name(name).count(count).cardCategory(board).build();
    }

    private static List<String> rulesBrokenBy(DeckCardEntity... cards) {
        return rulesBrokenBy(DeckEntity.builder().cards(List.of(cards)).build());
    }

    private static List<String> rulesBrokenBy(DeckEntity deck) {
        return new SixtyCardFormatRuleSet(Format.MODERN).validate(deck).stream().map(ValidationViolationDto::rule).toList();
    }

    @Test
    void sixtyCardsAtLeast() {
        assertThat(rulesBrokenBy(card("Mountain", 60, MAINBOARD))).isEmpty();
        assertThat(rulesBrokenBy(card("Mountain", 75, MAINBOARD))).isEmpty();
        assertThat(rulesBrokenBy(card("Mountain", 59, MAINBOARD), card("Island", 10, SIDEBOARD))).containsExactly("mainboard_size");
    }

    @Test
    void fifteenInTheSideboardAtMost() {
        assertThat(rulesBrokenBy(card("Mountain", 60, MAINBOARD), card("Island", 15, SIDEBOARD))).isEmpty();
        assertThat(rulesBrokenBy(card("Mountain", 60, MAINBOARD), card("Island", 16, SIDEBOARD))).containsExactly("sideboard_size");
    }

    @Test
    void fourCopiesAcrossTheMainDeckAndTheSideboard() {
        assertThat(rulesBrokenBy(card("Mountain", 60, MAINBOARD), card("Bolt", 3, MAINBOARD), card("Bolt", 1, SIDEBOARD))).isEmpty();
        assertThat(rulesBrokenBy(card("Mountain", 60, MAINBOARD), card("Bolt", 3, MAINBOARD), card("Bolt", 2, SIDEBOARD))).containsExactly("four_of");
        // The maybe board isn't in the deck, nor does it fill one up.
        assertThat(rulesBrokenBy(card("Mountain", 59, MAINBOARD), card("Island", 5, MAYBE_BOARD))).containsExactly("mainboard_size");
        assertThat(rulesBrokenBy(card("Mountain", 60, MAINBOARD), card("Bolt", 4, MAINBOARD), card("Bolt", 4, MAYBE_BOARD))).isEmpty();
    }

    @Test
    void noCommander() {
        assertThat(rulesBrokenBy(DeckEntity.builder().commander(List.of(card("Krenko", 1, null)))
                .cards(List.of(card("Mountain", 60, MAINBOARD))).build())).containsExactly("no_commander");
    }

    @Disabled("Ixian-Works/dracolich-mtg-deck-builder-api#41: cards whose text allows more than four copies")
    @Test
    void cardsThatAllowMoreThanFour() {
        assertThat(rulesBrokenBy(card("Swamp", 30, MAINBOARD), card("Relentless Rats", 30, MAINBOARD), card("Seven Dwarves", 7, MAINBOARD))).isEmpty();
    }

    @Test
    void anEntrySavedWithoutABoardIsMainDeck() {
        assertThat(rulesBrokenBy(card("Mountain", 60, null))).isEmpty();
    }
}
