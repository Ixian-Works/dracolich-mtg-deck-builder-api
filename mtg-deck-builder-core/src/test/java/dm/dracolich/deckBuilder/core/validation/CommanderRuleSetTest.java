package dm.dracolich.deckBuilder.core.validation;

import dm.dracolich.deckBuilder.data.entity.DeckCardEntity;
import dm.dracolich.deckBuilder.data.entity.DeckEntity;
import dm.dracolich.deckBuilder.dto.ValidationViolationDto;
import dm.dracolich.deckBuilder.dto.enums.CardCategory;
import dm.dracolich.mtgLibrary.dto.enums.Color;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static dm.dracolich.deckBuilder.dto.enums.CardCategory.MAINBOARD;
import static dm.dracolich.deckBuilder.dto.enums.CardCategory.MAYBE_BOARD;
import static dm.dracolich.deckBuilder.dto.enums.CardCategory.SIDEBOARD;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every Commander rule with a deck that passes and one that fails. A disabled test says what the
 * rules of the game ask and the rule set doesn't do yet; it fails today when enabled.
 */
class CommanderRuleSetTest {

    private static DeckCardEntity card(String name, int count, CardCategory board, Color... colours) {
        return DeckCardEntity.builder().cardId(name).name(name).count(count).cardCategory(board)
                .colors(Set.of(colours)).colorIdentity(Set.of(colours)).build();
    }

    /** The card as the library now snapshots one whose text allows any number of copies. */
    private static DeckCardEntity anyNumber(DeckCardEntity card) {
        card.setAnyNumberInDeck(true);
        return card;
    }

    /** The card as the library now snapshots one whose text allows at most {@code max} copies. */
    private static DeckCardEntity upTo(int max, DeckCardEntity card) {
        card.setMaxInDeck(max);
        return card;
    }

    private static DeckCardEntity red(String name) {
        return card(name, 1, null, Color.R);
    }

    /** A mono-red deck of exactly 100: the commanders, the cards given, and Mountains for the rest. */
    private static DeckEntity hundred(List<DeckCardEntity> commanders, DeckCardEntity... cards) {
        List<DeckCardEntity> list = new ArrayList<>(List.of(cards));
        int main = list.stream().filter(c -> c.getCardCategory() == MAINBOARD).mapToInt(DeckCardEntity::getCount).sum();
        list.add(card("Mountain", 100 - commanders.size() - main, MAINBOARD));
        return DeckEntity.builder().commander(new ArrayList<>(commanders)).cards(list).build();
    }

    private static List<String> rulesBrokenBy(DeckEntity deck) {
        return new CommanderRuleSet().validate(deck).stream().map(ValidationViolationDto::rule).toList();
    }

    @Test
    void aHundredCardSingletonDeckInItsColoursIsLegal() {
        assertThat(rulesBrokenBy(hundred(List.of(red("Krenko")), card("Shock", 1, MAINBOARD, Color.R), card("Sol Ring", 1, MAINBOARD)))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = {98, 100})
    void aDeckOf99Or101IsTheWrongSize(int mountains) {
        DeckEntity deck = DeckEntity.builder().commander(List.of(red("Krenko")))
                .cards(List.of(card("Mountain", mountains, MAINBOARD))).build();
        assertThat(rulesBrokenBy(deck)).containsExactly("deck_size");
    }

    @Test
    void oneOrTwoCommandersAndNotNoneOrThree() {
        assertThat(rulesBrokenBy(hundred(List.of(red("Rograkh"), red("Jeska"))))).isEmpty();
        assertThat(rulesBrokenBy(hundred(List.of()))).containsExactly("commander_required");
        assertThat(rulesBrokenBy(hundred(List.of(red("a"), red("b"), red("c"))))).containsExactly("commander_count");
    }

    @Test
    void aSecondCopyBreaksSingleton() {
        assertThat(rulesBrokenBy(hundred(List.of(red("Krenko")), card("Shock", 2, MAINBOARD, Color.R)))).containsExactly("singleton");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Plains", "Forest", "Wastes", "Snow-Covered Mountain"})
    void anyNumberOfABasicLand(String basic) {
        assertThat(rulesBrokenBy(hundred(List.of(red("Krenko")), card(basic, 20, MAINBOARD)))).isEmpty();
    }

    @Test
    void aCardOutsideTheCommandersColours() {
        assertThat(rulesBrokenBy(hundred(List.of(red("Krenko")), card("Counterspell", 1, MAINBOARD, Color.U)))).containsExactly("color_identity");
        assertThat(rulesBrokenBy(hundred(List.of(red("Krenko"), card("Thrasios", 1, null, Color.U)), card("Counterspell", 1, MAINBOARD, Color.U)))).isEmpty();
    }

    @Test
    void commanderHasNoSideboardSoItChangesNoAnswer() {
        assertThat(rulesBrokenBy(hundred(List.of(red("Krenko")), card("Counterspell", 2, SIDEBOARD, Color.U)))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Relentless Rats", "Persistent Petitioners", "Dragon's Approach"})
    void cardsThatAllowAnyNumberOfCopies(String name) {
        assertThat(rulesBrokenBy(hundred(List.of(red("Krenko")), anyNumber(card(name, 20, MAINBOARD))))).isEmpty();
    }

    @Test
    void sevenDwarvesUpToSeven() {
        assertThat(rulesBrokenBy(hundred(List.of(red("Krenko")), upTo(7, card("Seven Dwarves", 7, MAINBOARD, Color.R))))).isEmpty();
    }

    @Test
    void eightSevenDwarvesAreTooMany() {
        assertThat(rulesBrokenBy(hundred(List.of(red("Krenko")), upTo(7, card("Seven Dwarves", 8, MAINBOARD, Color.R))))).containsExactly("singleton");
    }

    @Test
    void anEntrySavedBeforeTheLimitWasRecordedIsJudgedAsOneCopy() {
        // Until it is added again and picks up the library's limit.
        assertThat(rulesBrokenBy(hundred(List.of(red("Krenko")), card("Relentless Rats", 20, MAINBOARD)))).containsExactly("singleton");
    }

    @Test
    void theCommanderAndTheSameCardInTheMainboardAreTwoCopies() {
        assertThat(rulesBrokenBy(hundred(List.of(red("Krenko")), card("Krenko", 1, MAINBOARD, Color.R)))).containsExactly("singleton");
    }

    @Test
    void theCommandersCardInTheSideboardOrMaybeBoardChangesNothing() {
        // Neither board is part of a Commander deck (#42).
        assertThat(rulesBrokenBy(hundred(List.of(red("Krenko")),
                card("Krenko", 1, SIDEBOARD, Color.R), card("Krenko", 1, MAYBE_BOARD, Color.R)))).isEmpty();
    }

    // ---- What the rule set doesn't do yet ----

    @Disabled("Ixian-Works/dracolich-mtg-deck-builder-api#43: the check reads a card's colours, not its colour identity")
    @Test
    void theIdentityCountsAndNotOnlyTheColours() {
        // A commander whose identity is wider than its colours, as with a two-faced one.
        DeckCardEntity twoFaced = card("Esika, God of the Tree", 1, null, Color.G);
        twoFaced.setColorIdentity(Set.of(Color.W, Color.U, Color.B, Color.R, Color.G));
        assertThat(rulesBrokenBy(hundred(List.of(twoFaced), card("Counterspell", 1, MAINBOARD, Color.U)))).isEmpty();
    }

    @Disabled("Ixian-Works/dracolich-mtg-deck-builder-api#43: a colourless card with a coloured identity passes")
    @Test
    void aColourlessCardWithAColouredIdentityIsOutside() {
        DeckCardEntity signet = card("Azorius Signet", 1, MAINBOARD);
        signet.setColorIdentity(Set.of(Color.W, Color.U));
        assertThat(rulesBrokenBy(hundred(List.of(red("Krenko")), signet))).containsExactly("color_identity");
    }

    @Test
    void theMaybeBoardIsNotInTheDeck() {
        assertThat(rulesBrokenBy(hundred(List.of(red("Krenko")), card("Counterspell", 2, MAYBE_BOARD, Color.U)))).isEmpty();
    }
}
