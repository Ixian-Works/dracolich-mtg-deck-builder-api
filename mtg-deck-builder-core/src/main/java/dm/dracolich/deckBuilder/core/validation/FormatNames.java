package dm.dracolich.deckBuilder.core.validation;

import dm.dracolich.mtgLibrary.dto.enums.Format;

import java.util.Arrays;
import java.util.stream.Collectors;

/** A format's name as a message says it: "Standard Brawl" for STANDARD_BRAWL. */
final class FormatNames {

    private FormatNames() {
    }

    static String of(Format format) {
        return Arrays.stream(format.name().split("_"))
                .map(word -> word.charAt(0) + word.substring(1).toLowerCase())
                .collect(Collectors.joining(" "));
    }
}
