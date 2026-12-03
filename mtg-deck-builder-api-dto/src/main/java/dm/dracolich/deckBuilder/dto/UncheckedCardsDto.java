package dm.dracolich.deckBuilder.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import dm.dracolich.deckBuilder.dto.enums.UncheckedReason;

import java.util.List;

/**
 * The cards a {@code legality_unknown} warning is about, for a caller that words it itself.
 *
 * @param all       whether it is every card that would have been checked
 * @param count     how many different cards, not copies
 * @param cardNames their names, in the deck's order
 */
public record UncheckedCardsDto(
        boolean all,
        int count,
        @JsonProperty("card_names") List<String> cardNames,
        UncheckedReason reason) { }
