package dm.dracolich.deckBuilder.core.validation;

import dm.dracolich.deckBuilder.core.cards.DeckCards;
import dm.dracolich.deckBuilder.dto.enums.CardCategory;
import dm.dracolich.deckBuilder.data.entity.DeckCardEntity;
import dm.dracolich.deckBuilder.data.entity.DeckEntity;
import dm.dracolich.deckBuilder.dto.ValidationViolationDto;
import dm.dracolich.deckBuilder.dto.enums.CardCategory;
import dm.dracolich.deckBuilder.dto.enums.ValidationSeverity;
import dm.dracolich.mtgLibrary.dto.enums.Color;
import dm.dracolich.mtgLibrary.dto.enums.Format;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Commander: 100 cards counting the commanders. It has no sideboard, so only the mainboard is checked. */
public class CommanderRuleSet implements FormatRuleSet {

    private final Format format;
    private final int deckSize;

    public CommanderRuleSet() {
        this(Format.COMMANDER, 100);
    }

    /** Commander and the formats built like it: singleton, with a commander and its colour identity. */
    public CommanderRuleSet(Format format, int deckSize) {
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

        validateCommanderPresence(deck, violations);
        validateDeckSize(deck, violations);
        validateSingleton(deck, violations);
        validateColorIdentity(deck, violations);

        return violations;
    }

    private void validateCommanderPresence(DeckEntity deck, List<ValidationViolationDto> violations) {
        if (deck.getCommander() == null || deck.getCommander().isEmpty()) {
            violations.add(new ValidationViolationDto(
                    "commander_required",
                    FormatNames.of(format) + " deck must have a commander",
                    null,
                    ValidationSeverity.ERROR));
            return;
        }
        if (deck.getCommander().size() > 2) {
            violations.add(new ValidationViolationDto(
                    "commander_count",
                    FormatNames.of(format) + " deck can have at most 2 commanders (Partner / Background)",
                    null,
                    ValidationSeverity.ERROR));
        }
    }

    private void validateDeckSize(DeckEntity deck, List<ValidationViolationDto> violations) {
        int total = DeckCards.copies(DeckCards.mainDeck(deck));
        if (total != deckSize) {
            int commanderCount = deck.getCommander() == null ? 0
                    : deck.getCommander().stream()
                            .mapToInt(c -> c.getCount() != null ? c.getCount() : 1)
                            .sum();
            int mainCount = total - commanderCount;
            violations.add(new ValidationViolationDto(
                    "deck_size",
                    FormatNames.of(format) + " decks must have exactly " + deckSize + " cards including the commander " +
                            "(got " + total + ": " + commanderCount + " commander + " + mainCount + " main)",
                    null,
                    ValidationSeverity.ERROR));
        }
    }

    /**
     * One copy of each card in the deck, the commanders included, so a commander that is also in the
     * mainboard is two copies. Basic lands and cards whose text allows more are the exceptions.
     */
    private void validateSingleton(DeckEntity deck, List<ValidationViolationDto> violations) {
        List<DeckCardEntity> cards = DeckCards.mainDeck(deck);
        DeckCards.copiesByCard(cards).forEach((name, count) -> {
            int limit = DeckCards.copyLimit(cards, name, 1);
            if (count <= limit) return;
            violations.add(new ValidationViolationDto(
                    "singleton",
                    limit == 1
                            ? name + " appears " + count + " times — " + FormatNames.of(format) + " is a singleton format"
                            : name + " appears " + count + " times — its own text allows at most " + limit,
                    name,
                    ValidationSeverity.ERROR));
        });
    }

    private void validateColorIdentity(DeckEntity deck, List<ValidationViolationDto> violations) {
        if (deck.getCommander() == null || deck.getCommander().isEmpty()) return;

        Set<Color> identity = EnumSet.noneOf(Color.class);
        for (DeckCardEntity c : deck.getCommander()) {
            if (c.getColors() != null) identity.addAll(c.getColors());
        }

        for (DeckCardEntity card : DeckCards.on(deck, CardCategory.MAINBOARD)) {
            if (card.getColors() == null || card.getColors().isEmpty()) continue;
            for (Color color : card.getColors()) {
                if (!identity.contains(color)) {
                    violations.add(new ValidationViolationDto(
                            "color_identity",
                            card.getName() + " has color " + color + " outside commander's identity " + identity,
                            card.getName(),
                            ValidationSeverity.ERROR));
                    break;
                }
            }
        }
    }
}
