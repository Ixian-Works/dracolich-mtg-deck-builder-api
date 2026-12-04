package dm.dracolich.deckBuilder.core.validation;

import dm.dracolich.mtgLibrary.dto.enums.Format;

import java.util.Arrays;
import java.util.stream.Collectors;

/** A format's name as a message says it, the same as the app's list of formats: "Standard Brawl" for STANDARD_BRAWL. */
final class FormatNames {

    private FormatNames() {
    }

    static String of(Format format) {
        return switch (format) {
            case DUEL -> "Duel Commander";
            case PRE_DH -> "Pre-DH";
            case OLDSCHOOL -> "Old School";
            case FUTURE -> "Future Standard";
            default -> Arrays.stream(format.name().split("_"))
                    .map(word -> word.charAt(0) + word.substring(1).toLowerCase())
                    .collect(Collectors.joining(" "));
        };
    }
}
