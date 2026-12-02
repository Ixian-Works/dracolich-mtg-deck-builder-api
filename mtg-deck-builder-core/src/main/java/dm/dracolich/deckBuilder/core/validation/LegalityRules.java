package dm.dracolich.deckBuilder.core.validation;

import dm.dracolich.deckBuilder.core.cards.DeckCards;
import dm.dracolich.deckBuilder.data.entity.DeckCardEntity;
import dm.dracolich.deckBuilder.data.entity.DeckEntity;
import dm.dracolich.deckBuilder.dto.ValidationViolationDto;
import dm.dracolich.deckBuilder.dto.enums.CardCategory;
import dm.dracolich.deckBuilder.dto.enums.ValidationSeverity;
import dm.dracolich.mtgLibrary.dto.CardDto;
import dm.dracolich.mtgLibrary.dto.enums.Format;
import dm.dracolich.mtgLibrary.dto.enums.Legality;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Whether each card of a deck may be played in its format, from the library's cards as they are now.
 * Nothing is kept on the deck, because a ban announcement would make a stored copy wrong.
 *
 * <p>A card the library has no answer for is never called illegal: it goes into one warning. That
 * is every card when the library can't be reached, and every card in a format the library holds no
 * legality for.</p>
 */
public final class LegalityRules {

    private static final int NAMED_IN_WARNING = 5;

    private LegalityRules() {
    }

    /**
     * @param library the library's cards by id; a card missing here is one it has no answer for
     * @param boards  the boards that are part of a deck in this format, besides the commanders
     */
    public static List<ValidationViolationDto> check(DeckEntity deck, Format format, Set<CardCategory> boards,
                                                     Map<String, CardDto> library) {
        // One entry per card: the same card can be in the main deck and the sideboard.
        Map<String, DeckCardEntity> cards = new LinkedHashMap<>();
        Map<String, Integer> copies = new LinkedHashMap<>();
        for (DeckCardEntity card : cardsIn(deck, format, boards)) {
            // An entry with no id can't be looked up, and comes out as unknown.
            String key = card.getCardId() != null ? card.getCardId() : "no id: " + card.getName();
            cards.putIfAbsent(key, card);
            copies.merge(key, card.getCount() != null ? card.getCount() : 1, Integer::sum);
        }

        List<ValidationViolationDto> violations = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        String in = FormatNames.of(format);
        cards.forEach((id, card) -> {
            CardDto known = library.get(id);
            Legality legality = known == null || known.getLegalities() == null ? null : known.getLegalities().get(format);
            String name = card.getName();
            switch (legality) {
                case null -> unknown.add(name);
                case BANNED -> violations.add(error("banned", name + " is banned in " + in, name));
                case NOT_LEGAL -> violations.add(error("not_legal", name + " is not legal in " + in, name));
                case RESTRICTED -> {
                    if (format == Format.DUEL) {
                        // Duel Commander's restricted cards are banned as the commander and allowed in the deck.
                        if (isCommander(deck, id)) {
                            violations.add(error("banned_as_commander", name + " is banned as a commander in " + in, name));
                        }
                    } else if (copies.get(id) > 1) {
                        violations.add(error("restricted", name + " is restricted in " + in + " to 1 copy (got "
                                + copies.get(id) + ")", name));
                    }
                }
                case LEGAL -> { }
            }
        });
        if (!unknown.isEmpty()) violations.add(notChecked(unknown, cards.size(), in));
        return violations;
    }

    private static boolean isCommander(DeckEntity deck, String cardId) {
        return deck.getCommander() != null
                && deck.getCommander().stream().anyMatch(c -> cardId.equals(c.getCardId()));
    }

    private static List<DeckCardEntity> cardsIn(DeckEntity deck, Format format, Set<CardCategory> boards) {
        List<DeckCardEntity> cards = new ArrayList<>();
        // Pauper Commander's commander follows a rule of its own, which the legality doesn't carry.
        if (deck.getCommander() != null && format != Format.PAUPER_COMMANDER) cards.addAll(deck.getCommander());
        if (deck.getCards() != null) {
            deck.getCards().stream().filter(c -> boards.contains(DeckCards.boardOf(c))).forEach(cards::add);
        }
        return cards;
    }

    private static ValidationViolationDto notChecked(List<String> unknown, int all, String format) {
        String which = unknown.size() == all
                ? "The cards' legality in " + format + " could not be checked"
                : "The legality in " + format + " could not be checked for "
                        + unknown.stream().limit(NAMED_IN_WARNING).collect(Collectors.joining(", "))
                        + (unknown.size() > NAMED_IN_WARNING ? " and " + (unknown.size() - NAMED_IN_WARNING) + " more" : "");
        return new ValidationViolationDto("legality_unknown", which, null, ValidationSeverity.WARNING);
    }

    private static ValidationViolationDto error(String rule, String message, String cardName) {
        return new ValidationViolationDto(rule, message, cardName, ValidationSeverity.ERROR);
    }
}
