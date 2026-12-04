package dm.dracolich.deckBuilder.core.stats;

import dm.dracolich.deckBuilder.data.entity.DeckCardEntity;
import dm.dracolich.deckBuilder.data.entity.DeckEntity;
import dm.dracolich.deckBuilder.dto.DeckStatsDto;
import dm.dracolich.deckBuilder.dto.enums.CardCategory;
import dm.dracolich.mtgLibrary.dto.enums.Color;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** How each statistic is worked out, on main-deck cards only. Which boards count is #27's, tested there. */
class DeckStatsNumbersTest {

    private static DeckCardEntity card(String name, String type, Double cmc, int count, Color... colours) {
        return DeckCardEntity.builder().cardId(name).name(name).typeLine(type).cmc(cmc).count(count)
                .colors(Set.of(colours)).cardCategory(CardCategory.MAINBOARD).build();
    }

    private static DeckStatsDto stats(DeckCardEntity... cards) {
        return DeckStatsCalculator.compute(DeckEntity.builder().cards(List.of(cards)).build());
    }

    private static DeckCardEntity lands(int count) {
        return card("Mountain", "Basic Land — Mountain", 0.0, count);
    }

    private static DeckCardEntity spells(int count) {
        return card("Bolt", "Instant", 1.0, count, Color.R);
    }

    @Test
    void theCurveBucketsByWholeManaValueAndLeavesLandsOut() {
        assertThat(stats(lands(10), spells(4), card("Ornithopter", "Artifact Creature — Thopter", 0.0, 2), card("Little Girl", "Creature", 0.5, 1))
                .manaCurve()).isEqualTo(Map.of(0, 3, 1, 4));
    }

    @Test
    void landsTypesAndTotals() {
        DeckStatsDto stats = stats(lands(10), card("Dryad Arbor", "Land Creature — Forest Dryad", 0.0, 1, Color.G), spells(4));
        assertThat(stats.cardCount()).isEqualTo(15);
        assertThat(stats.landCount()).isEqualTo(11);
        assertThat(stats.typeBreakdown()).isEqualTo(Map.of("Land", 11, "Creature", 1, "Instant", 4));
    }

    @Test
    void theColourPieIsRoundedToThreeDecimals() {
        assertThat(stats(spells(1), card("Shock Trooper", "Creature", 2.0, 1, Color.W), card("Opt", "Instant", 1.0, 1, Color.U)).colorPie())
                .isEqualTo(Map.of(Color.R, 0.333, Color.W, 0.333, Color.U, 0.333));
        assertThat(stats(lands(5)).colorPie()).isEmpty();
    }

    @Test
    void theAverageIsWeightedByCopiesLeavesLandsOutAndHasTwoDecimals() {
        assertThat(stats(lands(20), spells(2), card("Titan", "Creature", 6.0, 1)).averageCmc()).isEqualTo(2.67);
        assertThat(stats(lands(20)).averageCmc()).isEqualTo(0.0);
    }

    @Test
    void eachWarningStartsJustPastItsThreshold() {
        assertThat(stats(lands(30), spells(70)).warnings()).isEmpty();
        assertThat(stats(lands(29), spells(71)).warnings()).singleElement().asString().startsWith("Low land count (29/100)");
        assertThat(stats(lands(50), spells(50)).warnings()).isEmpty();
        assertThat(stats(lands(51), spells(49)).warnings()).singleElement().asString().startsWith("High land count (51/100)");
        assertThat(stats(lands(40), card("A", "Creature", 4.0, 30), card("B", "Creature", 5.0, 30)).warnings()).isEmpty();
        assertThat(stats(lands(40), card("A", "Creature", 4.0, 29), card("B", "Creature", 5.0, 31)).warnings())
                .singleElement().asString().startsWith("High average mana value (4.52)");
    }

    @Test
    void aDeckWithNoLandsIsWarnedAbout() {
        assertThat(stats(spells(60)).warnings()).singleElement().asString().startsWith("Low land count (0/60)");
    }

    @Test
    void aDeckJustStartedHasNoLandWarning() {
        assertThat(stats().warnings()).isEmpty();
        assertThat(stats(spells(3)).warnings()).isEmpty();
        assertThat(stats(lands(3)).warnings()).isEmpty();
        assertThat(stats(spells(19)).warnings()).isEmpty();
        assertThat(stats(spells(20)).warnings()).hasSize(1);
    }
}
