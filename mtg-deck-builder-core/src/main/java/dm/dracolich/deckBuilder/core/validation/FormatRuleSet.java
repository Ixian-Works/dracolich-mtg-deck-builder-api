package dm.dracolich.deckBuilder.core.validation;

import dm.dracolich.deckBuilder.data.entity.DeckEntity;
import dm.dracolich.deckBuilder.dto.ValidationViolationDto;
import dm.dracolich.deckBuilder.dto.enums.CardCategory;
import dm.dracolich.mtgLibrary.dto.enums.Format;

import java.util.List;
import java.util.Set;

public interface FormatRuleSet {
    Format format();
    List<ValidationViolationDto> validate(DeckEntity deck);

    /** The boards that are part of a deck in this format, besides the commanders. Never the maybe board. */
    default Set<CardCategory> boards() {
        return Set.of(CardCategory.MAINBOARD, CardCategory.SIDEBOARD);
    }
}
