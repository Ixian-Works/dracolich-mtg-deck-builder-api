package dm.dracolich.deckBuilder.core.validation;

import dm.dracolich.deckBuilder.core.cards.DeckCards;
import dm.dracolich.deckBuilder.data.entity.DeckCardEntity;
import dm.dracolich.deckBuilder.data.entity.DeckEntity;
import dm.dracolich.deckBuilder.dto.ValidationViolationDto;
import dm.dracolich.deckBuilder.dto.enums.CardCategory;
import dm.dracolich.deckBuilder.dto.enums.ValidationSeverity;
import dm.dracolich.mtgLibrary.dto.enums.Format;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class SixtyCardFormatRuleSet implements FormatRuleSet {

    private static final int MIN_MAINBOARD = 60;
    private static final int MAX_SIDEBOARD = 15;
    private static final int MAX_COPIES = 4;

    private final Format format;

    public SixtyCardFormatRuleSet(Format format) {
        this.format = format;
    }

    @Override
    public Format format() {
        return format;
    }

    @Override
    public List<ValidationViolationDto> validate(DeckEntity deck) {
        List<ValidationViolationDto> violations = new ArrayList<>();

        if (deck.getCommander() != null && !deck.getCommander().isEmpty()) {
            violations.add(new ValidationViolationDto(
                    "no_commander",
                    format + " decks do not have a commander",
                    null,
                    ValidationSeverity.ERROR));
        }

        validateMainboardSize(deck, violations);
        validateSideboardSize(deck, violations);
        validateFourOf(deck, violations);

        return violations;
    }

    private void validateMainboardSize(DeckEntity deck, List<ValidationViolationDto> violations) {
        int mainboard = DeckCards.copies(DeckCards.on(deck, CardCategory.MAINBOARD));
        if (mainboard < MIN_MAINBOARD) {
            violations.add(new ValidationViolationDto(
                    "mainboard_size",
                    "Mainboard must have at least " + MIN_MAINBOARD + " cards (got " + mainboard + ")",
                    null,
                    ValidationSeverity.ERROR));
        }
    }

    private void validateSideboardSize(DeckEntity deck, List<ValidationViolationDto> violations) {
        int sideboard = DeckCards.copies(DeckCards.on(deck, CardCategory.SIDEBOARD));
        if (sideboard > MAX_SIDEBOARD) {
            violations.add(new ValidationViolationDto(
                    "sideboard_size",
                    "Sideboard exceeds " + MAX_SIDEBOARD + " cards (got " + sideboard + ")",
                    null,
                    ValidationSeverity.ERROR));
        }
    }

    /**
     * At most four copies of each card across the boards that are part of the deck, the mainboard and
     * the sideboard. Basic lands and cards whose text allows more are the exceptions.
     */
    private void validateFourOf(DeckEntity deck, List<ValidationViolationDto> violations) {
        if (deck.getCards() == null) return;
        List<DeckCardEntity> cards = deck.getCards().stream()
                .filter(Objects::nonNull)
                .filter(c -> DeckCards.boardOf(c) != CardCategory.MAYBE_BOARD)
                .toList();
        DeckCards.copiesByCard(cards).forEach((name, count) -> {
            int limit = DeckCards.copyLimit(cards, name, MAX_COPIES);
            if (count <= limit) return;
            violations.add(new ValidationViolationDto(
                    "four_of",
                    limit == MAX_COPIES
                            ? name + " appears " + count + " times — max " + MAX_COPIES + " of any non-basic card"
                            : name + " appears " + count + " times — its own text allows at most " + limit,
                    name,
                    ValidationSeverity.ERROR));
        });
    }
}
