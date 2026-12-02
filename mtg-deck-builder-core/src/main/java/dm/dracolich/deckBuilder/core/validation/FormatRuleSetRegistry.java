package dm.dracolich.deckBuilder.core.validation;

import dm.dracolich.mtgLibrary.dto.enums.Format;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

@Component
public class FormatRuleSetRegistry {

    private final Map<Format, FormatRuleSet> rules;

    public FormatRuleSetRegistry() {
        rules = new EnumMap<>(Format.class);
        for (Format format : Format.values()) {
            rules.put(format, ruleSetFor(format));
        }
    }

    /** No default: a format added to the library's enum doesn't compile here until it has its rules. */
    private static FormatRuleSet ruleSetFor(Format format) {
        return switch (format) {
            case COMMANDER, DUEL, PRE_DH, PAUPER_COMMANDER, BRAWL, HISTORIC_BRAWL -> new CommanderRuleSet(format, 100);
            // Oathbreaker's 60 count the oathbreaker and its signature spell, held as the two commanders.
            case STANDARD_BRAWL, OATHBREAKER -> new CommanderRuleSet(format, 60);
            case GLADIATOR -> new SingletonFormatRuleSet(format, 100);
            case STANDARD, PIONEER, MODERN, LEGACY, VINTAGE, PAUPER, PENNY, HISTORIC, ALCHEMY, EXPLORER, TIMELESS,
                 OLDSCHOOL, PREMODERN, FUTURE -> new SixtyCardFormatRuleSet(format);
        };
    }

    public Optional<FormatRuleSet> get(Format format) {
        return Optional.ofNullable(rules.get(format));
    }
}
