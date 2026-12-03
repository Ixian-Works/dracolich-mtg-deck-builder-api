package dm.dracolich.deckBuilder.core.validation;

import dm.dracolich.deckBuilder.data.entity.DeckCardEntity;
import dm.dracolich.deckBuilder.data.entity.DeckEntity;
import dm.dracolich.deckBuilder.dto.ValidationViolationDto;
import dm.dracolich.deckBuilder.dto.enums.ValidationSeverity;
import dm.dracolich.mtgLibrary.dto.CardDto;
import dm.dracolich.mtgLibrary.dto.enums.Format;
import dm.dracolich.mtgLibrary.dto.enums.Legality;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Whether a Commander deck's commanders can be commanders, and can be so together. Both come from the
 * library's cards when the deck is checked (its {@code can_be_commander} and {@code pairings}, worked
 * out at import), and nothing is kept on the deck. The pairing rules are the ones the library's search
 * beside a commander uses.
 *
 * <p>Only Commander: the library works them out for that format, and a card banned there but allowed as
 * a Duel or Brawl commander has none. A card it has no answer for breaks no rule here, as before.</p>
 */
public final class CommanderPairRules {

    private static final String PARTNER = "partner";
    private static final String PARTNER_WITH = "partner_with:";
    private static final String PARTNER_GROUP = "partner_group:";
    private static final String FRIENDS_FOREVER = "friends_forever";
    private static final String CHOOSE_A_BACKGROUND = "choose_a_background";
    private static final String BACKGROUND = "background";
    private static final String DOCTORS_COMPANION = "doctors_companion";
    private static final String DOCTOR = "doctor";

    private CommanderPairRules() {
    }

    public static List<ValidationViolationDto> check(DeckEntity deck, Format format, LegalityRules.Library library) {
        List<DeckCardEntity> commanders = deck.getCommander();
        if (format != Format.COMMANDER || commanders == null || commanders.isEmpty()) return List.of();
        List<CardDto> cards = commanders.stream().map(c -> library.card(c.getCardId())).toList();

        // Exactly two, and a Background among them, is judged as a pair: alone it is no commander.
        boolean two = commanders.size() == 2;
        List<ValidationViolationDto> violations = new ArrayList<>();
        for (int i = 0; i < commanders.size(); i++) {
            CardDto card = cards.get(i);
            if (!answered(card) || Boolean.TRUE.equals(card.getCanBeCommander())) continue;
            if (two && has(card, BACKGROUND)) continue;
            violations.add(new ValidationViolationDto("commander_not_allowed",
                    commanders.get(i).getName() + " can't be a commander", commanders.get(i).getName(),
                    ValidationSeverity.ERROR));
        }
        if (two && violations.isEmpty() && answered(cards.get(0)) && answered(cards.get(1))
                && !together(cards.get(0), cards.get(1))) {
            violations.add(new ValidationViolationDto("commander_pair",
                    commanders.get(0).getName() + " and " + commanders.get(1).getName() + " can't be commanders together",
                    null, ValidationSeverity.ERROR));
        }
        return violations;
    }

    /**
     * Whether the library has worked the card out. Not for a card imported before the fields existed,
     * and not for one banned in Commander: {@link LegalityRules} names that one.
     */
    private static boolean answered(CardDto card) {
        if (card == null || card.getCanBeCommander() == null) return false;
        Legality legality = card.getLegalities() == null ? null : card.getLegalities().get(Format.COMMANDER);
        return legality == null || legality == Legality.LEGAL;
    }

    private static boolean together(CardDto one, CardDto other) {
        return !one.getId().equals(other.getId()) && (allows(one, other) || allows(other, one));
    }

    /** Whether one of {@code one}'s pairings allows {@code other} beside it. */
    private static boolean allows(CardDto one, CardDto other) {
        return pairings(one).stream().anyMatch(pairing -> switch (pairing) {
            case PARTNER, FRIENDS_FOREVER -> has(other, pairing);
            case CHOOSE_A_BACKGROUND -> has(other, BACKGROUND);
            case DOCTORS_COMPANION -> has(other, DOCTOR);
            default -> pairing.startsWith(PARTNER_GROUP) ? has(other, pairing)
                    : pairing.startsWith(PARTNER_WITH) && isNamed(other, pairing.substring(PARTNER_WITH.length()));
        });
    }

    /** By the card's whole name or one of its faces', as the library's search has it. */
    private static boolean isNamed(CardDto card, String name) {
        String whole = card.getName() == null ? "" : card.getName().toLowerCase(Locale.ROOT);
        String wanted = name.toLowerCase(Locale.ROOT);
        return whole.equals(wanted) || Arrays.asList(whole.split(" // ")).contains(wanted);
    }

    private static boolean has(CardDto card, String pairing) {
        return pairings(card).contains(pairing);
    }

    private static Set<String> pairings(CardDto card) {
        return card.getPairings() != null ? card.getPairings() : Set.of();
    }
}
