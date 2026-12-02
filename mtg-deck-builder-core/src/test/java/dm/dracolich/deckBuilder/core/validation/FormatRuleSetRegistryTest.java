package dm.dracolich.deckBuilder.core.validation;

import dm.dracolich.deckBuilder.data.entity.DeckCardEntity;
import dm.dracolich.deckBuilder.data.entity.DeckEntity;
import dm.dracolich.deckBuilder.dto.ValidationViolationDto;
import dm.dracolich.deckBuilder.dto.enums.CardCategory;
import dm.dracolich.mtgLibrary.dto.enums.Color;
import dm.dracolich.mtgLibrary.dto.enums.Format;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class FormatRuleSetRegistryTest {

    private final FormatRuleSetRegistry registry = new FormatRuleSetRegistry();

    private static DeckCardEntity mountains(int count) {
        return DeckCardEntity.builder().cardId("m").name("Mountain").count(count).cardCategory(CardCategory.MAINBOARD).build();
    }

    private List<String> rulesBrokenBy(Format format, DeckEntity deck) {
        return registry.get(format).orElseThrow().validate(deck).stream().map(ValidationViolationDto::rule).toList();
    }

    @ParameterizedTest
    @EnumSource(Format.class)
    void everyFormatHasItsOwnRules(Format format) {
        assertThat(registry.get(format)).get().extracting(FormatRuleSet::format).isEqualTo(format);
    }

    @ParameterizedTest
    @CsvSource({"COMMANDER,99", "DUEL,99", "PRE_DH,99", "PAUPER_COMMANDER,99", "BRAWL,99", "HISTORIC_BRAWL,99",
            "STANDARD_BRAWL,59", "OATHBREAKER,59"})
    void aCommanderFormatHasItsExactSize(Format format, int mountains) {
        DeckCardEntity commander = DeckCardEntity.builder().cardId("k").name("Krenko").count(1)
                .colors(Set.of(Color.R)).colorIdentity(Set.of(Color.R)).build();
        assertThat(rulesBrokenBy(format, DeckEntity.builder().commander(List.of(commander)).cards(List.of(mountains(mountains))).build())).isEmpty();
        assertThat(rulesBrokenBy(format, DeckEntity.builder().commander(List.of(commander)).cards(List.of(mountains(mountains - 1))).build()))
                .containsExactly("deck_size");
        assertThat(rulesBrokenBy(format, DeckEntity.builder().cards(List.of(mountains(mountains + 1))).build()))
                .containsExactly("commander_required");
    }

    @ParameterizedTest
    @CsvSource({"PRE_DH,Pre-DH", "DUEL,Duel Commander", "OLDSCHOOL,Old School", "FUTURE,Future Standard",
            "STANDARD_BRAWL,Standard Brawl", "MODERN,Modern"})
    void aFormatIsCalledWhatTheAppCallsIt(Format format, String name) {
        assertThat(FormatNames.of(format)).isEqualTo(name);
    }

    @Test
    void gladiatorIsAHundredSinglesWithNoCommander() {
        DeckCardEntity shocks = DeckCardEntity.builder().cardId("s").name("Shock").count(2).build();
        assertThat(rulesBrokenBy(Format.GLADIATOR, DeckEntity.builder().cards(List.of(mountains(100))).build())).isEmpty();
        assertThat(rulesBrokenBy(Format.GLADIATOR, DeckEntity.builder().cards(List.of(mountains(98), shocks)).build())).containsExactly("singleton");
        assertThat(rulesBrokenBy(Format.GLADIATOR, DeckEntity.builder().commander(List.of(shocks)).cards(List.of(mountains(60))).build()))
                .containsExactly("no_commander", "deck_size");
    }

    @Test
    void legacyIsSixtyCards() {
        assertThat(rulesBrokenBy(Format.LEGACY, DeckEntity.builder().cards(List.of(mountains(60))).build())).isEmpty();
        assertThat(rulesBrokenBy(Format.LEGACY, DeckEntity.builder().cards(List.of(mountains(59))).build())).containsExactly("mainboard_size");
    }
}
