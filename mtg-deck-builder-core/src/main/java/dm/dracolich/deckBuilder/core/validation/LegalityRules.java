package dm.dracolich.deckBuilder.core.validation;

import dm.dracolich.deckBuilder.core.cards.DeckCards;
import dm.dracolich.deckBuilder.data.entity.DeckCardEntity;
import dm.dracolich.deckBuilder.data.entity.DeckEntity;
import dm.dracolich.deckBuilder.dto.UncheckedCardsDto;
import dm.dracolich.deckBuilder.dto.ValidationViolationDto;
import dm.dracolich.deckBuilder.dto.enums.CardCategory;
import dm.dracolich.deckBuilder.dto.enums.UncheckedReason;
import dm.dracolich.deckBuilder.dto.enums.ValidationSeverity;
import dm.dracolich.mtgLibrary.dto.CardDto;
import dm.dracolich.mtgLibrary.dto.enums.Format;
import dm.dracolich.mtgLibrary.dto.enums.Legality;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
     * What the library said about a deck's cards.
     *
     * @param cards    the cards it has, by id
     * @param answered false when it could not be reached
     */
    public record Library(Map<String, CardDto> cards, boolean answered) {

        public static Library of(Map<String, CardDto> cards) {
            return new Library(cards, true);
        }

        public static Library unavailable() {
            return new Library(Map.of(), false);
        }

        private CardDto card(String id) {
            return id == null ? null : cards.get(id);
        }
    }

    /**
     * @param boards the boards that are part of a deck in this format, besides the commanders
     */
    public static List<ValidationViolationDto> check(DeckEntity deck, Format format, Set<CardCategory> boards,
                                                     Library library) {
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
        List<DeckCardEntity> unknown = new ArrayList<>();
        String in = FormatNames.of(format);
        cards.forEach((id, card) -> {
            CardDto known = library.card(id);
            Legality legality = known == null || known.getLegalities() == null ? null : known.getLegalities().get(format);
            String name = card.getName();
            switch (legality) {
                case null -> unknown.add(card);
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
        if (!unknown.isEmpty()) violations.add(notChecked(unknown, cards.size(), format, library));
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

    private static ValidationViolationDto notChecked(List<DeckCardEntity> unknown, int all, Format format, Library library) {
        List<String> names = unknown.stream().map(DeckCardEntity::getName).filter(Objects::nonNull).toList();
        UncheckedCardsDto unchecked = new UncheckedCardsDto(unknown.size() == all, unknown.size(), names,
                reason(unknown, format, library));
        String in = FormatNames.of(format);
        String which = unchecked.all()
                ? "The cards' legality in " + in + " could not be checked"
                : "The legality in " + in + " could not be checked for "
                        + names.stream().limit(NAMED_IN_WARNING).collect(Collectors.joining(", "))
                        + (names.size() > NAMED_IN_WARNING ? " and " + (names.size() - NAMED_IN_WARNING) + " more" : "");
        return new ValidationViolationDto("legality_unknown", which, null, ValidationSeverity.WARNING, unchecked);
    }

    /**
     * Scryfall lists every format it publishes on every card. So a card that has legalities, but none
     * in this format, says that the format has no data and not that the card is missing some.
     */
    private static UncheckedReason reason(List<DeckCardEntity> unknown, Format format, Library library) {
        if (!library.answered()) return UncheckedReason.LIBRARY_UNAVAILABLE;
        boolean formatIsKnown = library.cards().values().stream()
                .anyMatch(card -> card.getLegalities() != null && card.getLegalities().containsKey(format));
        boolean hasOtherFormats = unknown.stream().map(card -> library.card(card.getCardId()))
                .anyMatch(card -> card != null && card.getLegalities() != null && !card.getLegalities().isEmpty());
        return hasOtherFormats && !formatIsKnown ? UncheckedReason.FORMAT_HAS_NO_DATA : UncheckedReason.CARDS_HAVE_NO_DATA;
    }

    private static ValidationViolationDto error(String rule, String message, String cardName) {
        return new ValidationViolationDto(rule, message, cardName, ValidationSeverity.ERROR);
    }
}
