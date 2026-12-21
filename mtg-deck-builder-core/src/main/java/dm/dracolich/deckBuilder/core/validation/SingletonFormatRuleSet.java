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
import java.util.Set;

/** One copy of each card, an exact size, no commander and no sideboard: Gladiator. */
public class SingletonFormatRuleSet implements FormatRuleSet {

    private final Format format;
    private final int deckSize;

    public SingletonFormatRuleSet(Format format, int deckSize) {
        this.format = format;
        this.deckSize = deckSize;
    }

    @Override
    public Format format() {
        return format;
    }

    @Override
    public Set<CardCategory> boards() {
        return Set.of(CardCategory.MAINBOARD);
    }

    @Override
    public List<ValidationViolationDto> validate(DeckEntity deck) {
        List<ValidationViolationDto> violations = new ArrayList<>();
        String name = FormatNames.of(format);
        if (deck.getCommander() != null && !deck.getCommander().isEmpty()) {
            violations.add(new ValidationViolationDto("no_commander", name + " decks do not have a commander",
                    null, ValidationSeverity.ERROR));
        }

        List<DeckCardEntity> main = deck.getCards() == null ? List.of() : deck.getCards().stream()
                .filter(c -> DeckCards.boardOf(c) == CardCategory.MAINBOARD).toList();
        int total = main.stream().mapToInt(c -> c.getCount() != null ? c.getCount() : 1).sum();
        if (total != deckSize) {
            violations.add(new ValidationViolationDto("deck_size",
                    name + " decks must have exactly " + deckSize + " cards (got " + total + ")",
                    null, ValidationSeverity.ERROR));
        }
        DeckCards.copiesByCard(main).forEach((card, count) -> {
            int limit = DeckCards.copyLimit(main, card, 1);
            if (count <= limit) return;
            violations.add(new ValidationViolationDto("singleton",
                    limit == 1
                            ? card + " appears " + count + " times — " + name + " is a singleton format"
                            : card + " appears " + count + " times — its own text allows at most " + limit,
                    card, ValidationSeverity.ERROR));
        });
        return violations;
    }
}
