package dm.dracolich.deckBuilder.dto.enums;

/** Why cards' legality could not be checked. */
public enum UncheckedReason {
    /** The card library holds no legality for this format. Trying again doesn't help. */
    FORMAT_HAS_NO_DATA,
    /** The card library holds no legality for these cards, though it does for others in this format. */
    CARDS_HAVE_NO_DATA,
    /** The card library could not be reached. Trying again later may help. */
    LIBRARY_UNAVAILABLE
}
