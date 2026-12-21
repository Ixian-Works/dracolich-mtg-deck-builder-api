package dm.dracolich.deckBuilder.core.validation;

import dm.dracolich.deckBuilder.data.entity.DeckCardEntity;
import dm.dracolich.deckBuilder.data.entity.DeckEntity;
import dm.dracolich.deckBuilder.dto.ValidationViolationDto;
import dm.dracolich.deckBuilder.dto.enums.CardCategory;
import dm.dracolich.mtgLibrary.dto.enums.Format;
import org.junit.jupiter.api.Test;

import java.util.List;

import static dm.dracolich.deckBuilder.dto.enums.CardCategory.MAINBOARD;
import static org.assertj.core.api.Assertions.assertThat;

/** Gladiator's rules: one copy of each card in a deck of exactly 100, unless a card's own text allows more. */
class SingletonFormatRuleSetTest {

    private static DeckCardEntity card(String name, int count, CardCategory board) {
        return DeckCardEntity.builder().cardId(name).name(name).count(count).cardCategory(board).build();
    }

    private static List<String> rulesBrokenBy(DeckCardEntity... cards) {
        return new SingletonFormatRuleSet(Format.GLADIATOR, 100).validate(DeckEntity.builder().cards(List.of(cards)).build())
                .stream().map(ValidationViolationDto::rule).toList();
    }

    @Test
    void oneCopyOfEachCard() {
        assertThat(rulesBrokenBy(card("Swamp", 98, MAINBOARD), card("Shock", 2, MAINBOARD))).containsExactly("singleton");
    }

    @Test
    void anyNumberWhereTheCardsTextAllowsIt() {
        DeckCardEntity rats = card("Relentless Rats", 30, MAINBOARD);
        rats.setAnyNumberInDeck(true);
        assertThat(rulesBrokenBy(card("Swamp", 70, MAINBOARD), rats)).isEmpty();
    }

    @Test
    void upToTheCardsOwnNumber() {
        DeckCardEntity seven = card("Seven Dwarves", 7, MAINBOARD);
        seven.setMaxInDeck(7);
        assertThat(rulesBrokenBy(card("Mountain", 93, MAINBOARD), seven)).isEmpty();
        seven.setCount(8);
        assertThat(rulesBrokenBy(card("Mountain", 92, MAINBOARD), seven)).containsExactly("singleton");
    }
}
