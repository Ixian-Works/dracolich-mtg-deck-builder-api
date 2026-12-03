package dm.dracolich.deckBuilder.web.controller;

import dm.dracolich.deckBuilder.core.service.DeckService;
import dm.dracolich.deckBuilder.dto.AddCardsRequest;
import dm.dracolich.deckBuilder.dto.CardMoveRequest;
import dm.dracolich.deckBuilder.dto.CardMoveResultDto;
import dm.dracolich.deckBuilder.dto.CardRequest;
import dm.dracolich.deckBuilder.dto.CreateDeckRequest;
import dm.dracolich.deckBuilder.dto.DeckAnalysisDto;
import dm.dracolich.deckBuilder.dto.DeckDto;
import dm.dracolich.deckBuilder.dto.DeckStatsDto;
import dm.dracolich.deckBuilder.dto.DeckValidationDto;
import dm.dracolich.deckBuilder.dto.ImportCheckDto;
import dm.dracolich.deckBuilder.dto.ImportDeckRequest;
import dm.dracolich.deckBuilder.dto.MakeCommanderRequest;
import dm.dracolich.deckBuilder.dto.ImportValidateRequest;
import dm.dracolich.deckBuilder.dto.UpdateCardRequest;
import dm.dracolich.deckBuilder.dto.UpdateDeckRequest;
import dm.dracolich.deckBuilder.dto.ValidateDeckRequest;
import dm.dracolich.deckBuilder.dto.enums.CardCategory;
import dm.dracolich.deckBuilder.dto.enums.DeckStatus;
import dm.dracolich.deckBuilder.dto.enums.Visibility;
import dm.dracolich.forge.security.AnonCookieFilter;
import dm.dracolich.forge.security.AnonCookieSigner;
import dm.dracolich.mtgLibrary.dto.enums.Format;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("decks")
@Tag(name = "Decks")
@RequiredArgsConstructor
public class DeckController {
    private final DeckService service;
    private final AnonCookieSigner anonCookieSigner;

    @Operation(summary = "Create a new deck", description = "Creates a new deck")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Deck created successfully",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "400", description = "Validation error",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "404", description = "Card not found",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "503", description = "Internal server error",
                    content = @Content(schema = @Schema(implementation = DeckDto.class)))
    })
    @PostMapping(path = {"/"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<DeckDto> createDeck(@Valid @RequestBody CreateDeckRequest request) {
        return service.createDeck(request);
    }

    @Operation(summary = "Add card to deck", description = "Add a new card to a existing deck")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Card added successfully",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "400", description = "Validation error",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "404", description = "Card not found",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "503", description = "Internal server error",
                    content = @Content(schema = @Schema(implementation = DeckDto.class)))
    })
    @PostMapping(path = {"/{id}/cards"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<DeckDto> addCardToDeck(@PathVariable String id,
                                 @Valid @RequestBody CardRequest request) {
        return service.addCardToDeck(id, request);
    }

    @Operation(summary = "Add many cards", description = "Add a list of cards to a deck the caller owns, in one write, each merging with an entry already on its board. Applied together or not at all: one card the library doesn't have refuses the whole request and changes nothing. At most 250 cards.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Cards added",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "400", description = "An empty list, more than 250 cards, or a count below 1"),
            @ApiResponse(responseCode = "401", description = "Not the deck's owner"),
            @ApiResponse(responseCode = "404", description = "The deck, or a card in the list, doesn't exist (DMD033)"),
            @ApiResponse(responseCode = "409", description = "The deck kept changing under the write (DMD048)")
    })
    @PostMapping(path = {"/{id}/cards/batch"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<DeckDto> addCardsToDeck(@PathVariable String id,
                                        @Valid @RequestBody AddCardsRequest request) {
        return service.addCardsToDeck(id, request);
    }

    @Operation(summary = "Move cards between boards", description = "Several moves in one write: each moves count copies (every copy when absent) of the card's entry on from (the main deck when absent) to another board, merging with an entry already there. Applied together or not at all. The answer is the deck and the moves that merged into an existing entry, with that entry's count. At most 250 moves.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "The deck after the moves, and what merged",
                    content = @Content(schema = @Schema(implementation = CardMoveResultDto.class))),
            @ApiResponse(responseCode = "400", description = "An invalid move, such as more copies than the board holds or a move to the same board (DMD044)"),
            @ApiResponse(responseCode = "401", description = "Not the deck's owner"),
            @ApiResponse(responseCode = "404", description = "The deck, or a card on the board named, doesn't exist (DMD033)"),
            @ApiResponse(responseCode = "409", description = "The deck kept changing under the write (DMD048)")
    })
    @PostMapping(path = {"/{id}/cards/moves"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<CardMoveResultDto> moveCards(@PathVariable String id, @Valid @RequestBody CardMoveRequest request) {
        return service.moveCards(id, request);
    }

    @Operation(summary = "Make a card the commander", description = "One copy of a card in the deck leaves its board (card_category, the main deck when absent) and becomes the deck's commander, or its second commander, in one write. A deck has at most two commanders.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "The deck with its new commander",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "400", description = "The deck has two commanders already, or the card is one (DMD044)"),
            @ApiResponse(responseCode = "401", description = "Not the deck's owner"),
            @ApiResponse(responseCode = "404", description = "The deck, or the card on that board, doesn't exist (DMD033)"),
            @ApiResponse(responseCode = "409", description = "The deck kept changing under the write (DMD048)")
    })
    @PostMapping(path = {"/{id}/commander"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<DeckDto> makeCommander(@PathVariable String id, @Valid @RequestBody MakeCommanderRequest request) {
        return service.makeCommander(id, request);
    }

    @Operation(summary = "Update deck metadata", description = "Update deck metadata (name, description, format, status, visibility) and the commanders (commander_ids: one, or two for partners; an empty list removes them). Only non-null fields are applied. Anon owners cannot promote a deck off PRIVATE.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Deck updated successfully",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "400", description = "Validation error",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "404", description = "Deck not found",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "503", description = "Internal server error",
                    content = @Content(schema = @Schema(implementation = DeckDto.class)))
    })
    @PutMapping(path = {"/{id}"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<DeckDto> updateDeck(@PathVariable String id,
                                    @Valid @RequestBody UpdateDeckRequest request) {
        return service.updateDeck(id, request);
    }

    @Operation(summary = "Update a card in a deck", description = "Change the count of the card's entry in the ?category= board (default MAINBOARD), move it to the board in the body's card_category, or both. Moving into a board that already holds the card merges the two entries. With move_count and card_category, only that many copies move and the rest stay; move_count can't be given with count. To remove the card, use DELETE.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Card updated successfully",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "400", description = "Validation error",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "404", description = "Card not found in deck",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "503", description = "Internal server error",
                    content = @Content(schema = @Schema(implementation = DeckDto.class)))
    })
    @PutMapping(path = {"/{id}/cards/{cardId}"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<DeckDto> updateCardInDeck(@PathVariable String id,
                                          @PathVariable String cardId,
                                          @RequestParam(required = false) CardCategory category,
                                          @Valid @RequestBody UpdateCardRequest request) {
        return service.updateCardInDeck(id, cardId, category, request);
    }

    @Operation(summary = "Claim an anon deck", description = "Transfer ownership of an anon-owned deck to the authenticated user. Requires a valid anon cookie matching the deck's anon owner. Returns 409 if already claimed.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Deck claimed successfully",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "404", description = "Deck not found",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "409", description = "Deck already claimed",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "503", description = "Internal server error",
                    content = @Content(schema = @Schema(implementation = DeckDto.class)))
    })
    @PostMapping(path = {"/{id}/claim"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<DeckDto> claimDeck(@PathVariable String id, ServerWebExchange exchange) {
        String cookieAnonId = AnonCookieFilter.readAnonIdCookie(exchange, anonCookieSigner).orElse(null);
        return service.claimDeck(id, cookieAnonId);
    }

    @Operation(summary = "Copy deck", description = "Copy a deck into the caller's account: one's own deck whatever its visibility, anyone else's only if public. The copy is private; a duplicate of one's own deck is named \"<name> (copy)\" and a copy of someone else's keeps its name. It keeps copied_from_id, and has no AI session or cache. Guests are refused.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Deck copied successfully",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "400", description = "Validation error",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "401", description = "Not signed in, a guest, or a deck the caller can't read",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "404", description = "Deck not found",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "503", description = "Internal server error",
                    content = @Content(schema = @Schema(implementation = DeckDto.class)))
    })
    @PostMapping(path = {"/{id}/copy"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<DeckDto> copyDeck(@PathVariable String id) {
        return service.copyDeck(id);
    }

    @Operation(summary = "List user's decks", description = "Paginated list of decks owned by the authenticated user, with optional filters by format, status, and visibility. Sorted by last modified DESC.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Decks retrieved successfully",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "503", description = "Internal server error",
                    content = @Content(schema = @Schema(implementation = DeckDto.class)))
    })
    @GetMapping(path = {"/"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<Page<DeckDto>> listUserDecks(
            @RequestParam(required = false) Format format,
            @RequestParam(required = false) DeckStatus status,
            @RequestParam(required = false) Visibility visibility,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.listUserDecks(format, status, visibility, page, size);
    }

    @Operation(summary = "List popular public decks", description = "Public decks ranked by favorites count (DESC), tie-broken by created_at DESC. Optional format filter.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Decks retrieved successfully",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "503", description = "Internal server error",
                    content = @Content(schema = @Schema(implementation = DeckDto.class)))
    })
    @GetMapping(path = {"/popular"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<Page<DeckDto>> listPopularDecks(
            @RequestParam(required = false) Format format,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.listPopularDecks(format, page, size);
    }

    @Operation(summary = "List latest public decks", description = "Public decks sorted by created_at DESC. Optional format filter.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Decks retrieved successfully",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "503", description = "Internal server error",
                    content = @Content(schema = @Schema(implementation = DeckDto.class)))
    })
    @GetMapping(path = {"/latest"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<Page<DeckDto>> listLatestDecks(
            @RequestParam(required = false) Format format,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.listLatestDecks(format, page, size);
    }

    @Operation(summary = "Fetch deck by Id", description = "Fetch an existing deck by Id")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Deck retrieved successfully",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "404", description = "Deck not found",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "503", description = "Internal server error",
                    content = @Content(schema = @Schema(implementation = DeckDto.class)))
    })
    @GetMapping(path = {"/{id}"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<DeckDto> fetchDeckById(@PathVariable String id) {
        return service.fetchDeckById(id);
    }

    @Operation(summary = "Delete deck", description = "Delete deck from user's library")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Deck deleted. The payload is true"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "404", description = "Deck not found"),
            @ApiResponse(responseCode = "503", description = "Internal server error")
    })
    @DeleteMapping(path = {"/{id}"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<?> deleteDeck(@PathVariable String id) {
        return service.deleteDeckById(id);
    }

    @Operation(summary = "Remove card from deck", description = "Remove the card's entry from the ?category= board (default MAINBOARD). Entries of the same card in other boards stay. 404 if the board doesn't hold the card.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Card removed successfully"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "404", description = "Card not found"),
            @ApiResponse(responseCode = "503", description = "Internal server error")
    })
    @DeleteMapping(path = {"/{id}/cards/{cardId}"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<?> deleteCardFromDeck(@PathVariable String id,
                                      @PathVariable String cardId,
                                      @RequestParam(required = false) CardCategory category) {
        return service.removeCardFromDeck(id, cardId, category);
    }

    @Operation(summary = "Validate an unsaved deck", description = "Returns full validation + stats for a deck submitted in the request body, without persisting. Useful for anon users wanting a quick analysis.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Analysis computed successfully",
                    content = @Content(schema = @Schema(implementation = DeckAnalysisDto.class))),
            @ApiResponse(responseCode = "400", description = "Validation error",
                    content = @Content(schema = @Schema(implementation = DeckAnalysisDto.class))),
            @ApiResponse(responseCode = "404", description = "Card not found",
                    content = @Content(schema = @Schema(implementation = DeckAnalysisDto.class))),
            @ApiResponse(responseCode = "503", description = "MTG Library unavailable",
                    content = @Content(schema = @Schema(implementation = DeckAnalysisDto.class)))
    })
    @PostMapping(path = {"/validate"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<DeckAnalysisDto> validateUnsavedDeck(@Valid @RequestBody ValidateDeckRequest request) {
        return service.validateUnsavedDeck(request);
    }

    @Operation(summary = "Get deck stats", description = "Deterministic stats (mana curve, color pie, type breakdown, average CMC, deterministic warnings) for a saved deck. No AI.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Stats retrieved successfully",
                    content = @Content(schema = @Schema(implementation = DeckStatsDto.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized",
                    content = @Content(schema = @Schema(implementation = DeckStatsDto.class))),
            @ApiResponse(responseCode = "404", description = "Deck not found",
                    content = @Content(schema = @Schema(implementation = DeckStatsDto.class)))
    })
    @GetMapping(path = {"/{id}/stats"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<DeckStatsDto> fetchDeckStats(@PathVariable String id) {
        return service.fetchDeckStats(id);
    }

    @Operation(summary = "Validate a saved deck", description = "Runs the format's rules against a saved deck, and the cards' legality as the card library has it now. A card whose legality the library can't answer for is a warning (legality_unknown), never an error. No AI.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Validation computed successfully",
                    content = @Content(schema = @Schema(implementation = DeckValidationDto.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized",
                    content = @Content(schema = @Schema(implementation = DeckValidationDto.class))),
            @ApiResponse(responseCode = "404", description = "Deck not found",
                    content = @Content(schema = @Schema(implementation = DeckValidationDto.class)))
    })
    @GetMapping(path = {"/{id}/validate"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<DeckValidationDto> fetchDeckValidation(@PathVariable String id) {
        return service.fetchDeckValidation(id);
    }

    @Operation(summary = "Import a deck from text", description = "Parses a Scryfall/Moxfield-style decklist (count + name per line, // section markers) and persists as a new deck. Strict mode: any unresolved card fails the entire import with per-line error messages.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Deck imported successfully",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "400", description = "Validation error, or deck text longer than 20,000 characters (DMD050)",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "422", description = "Import failed (per-line errors in response)",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "503", description = "MTG Library unavailable",
                    content = @Content(schema = @Schema(implementation = DeckDto.class)))
    })
    @PostMapping(path = {"/import"},
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<DeckDto> importDeck(@Valid @RequestBody ImportDeckRequest request) {
        return service.importDeck(request);
    }

    @Operation(summary = "Import a deck from text (plain text body)", description = "Same as POST /decks/import but accepts a raw text/plain body — useful for pasting decklists without JSON escaping. Metadata travels as query params.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Deck imported successfully",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "400", description = "Deck text longer than 20,000 characters (DMD050)"),
            @ApiResponse(responseCode = "422", description = "Import failed (per-line errors in response)",
                    content = @Content(schema = @Schema(implementation = DeckDto.class))),
            @ApiResponse(responseCode = "503", description = "MTG Library unavailable",
                    content = @Content(schema = @Schema(implementation = DeckDto.class)))
    })
    @PostMapping(path = {"/import"},
            consumes = MediaType.TEXT_PLAIN_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<DeckDto> importDeckFromText(
            @RequestParam Format format,
            @RequestParam String name,
            @RequestParam(required = false) String description,
            @RequestParam(required = false, name = "deck_status") DeckStatus deckStatus,
            @RequestParam(required = false) Visibility visibility,
            @RequestBody String deckText) {
        return service.importDeck(new ImportDeckRequest(format, name, description, deckStatus, visibility, deckText));
    }

    @Operation(summary = "Export a deck to text", description = "Returns the deck in Scryfall-compatible text format (cards before any marker = mainboard, // Commander / // Sideboard / // Maybeboard sections). Visibility-respecting: private decks require ownership.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Deck exported successfully",
                    content = @Content(mediaType = MediaType.TEXT_PLAIN_VALUE)),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "404", description = "Deck not found")
    })
    @GetMapping(path = {"/{id}/export"}, produces = MediaType.TEXT_PLAIN_VALUE)
    public Mono<String> exportDeck(@PathVariable String id) {
        return service.exportDeck(id);
    }

    @Operation(summary = "Validate an imported deck text", description = "Parses a decklist and returns full validation + stats without persisting. Strict mode: any unresolved card fails with per-line error messages.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Analysis computed successfully",
                    content = @Content(schema = @Schema(implementation = DeckAnalysisDto.class))),
            @ApiResponse(responseCode = "400", description = "Validation error, or deck text longer than 20,000 characters (DMD050)",
                    content = @Content(schema = @Schema(implementation = DeckAnalysisDto.class))),
            @ApiResponse(responseCode = "422", description = "Import failed (per-line errors in response)",
                    content = @Content(schema = @Schema(implementation = DeckAnalysisDto.class))),
            @ApiResponse(responseCode = "503", description = "MTG Library unavailable",
                    content = @Content(schema = @Schema(implementation = DeckAnalysisDto.class)))
    })
    @PostMapping(path = {"/import/validate"},
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<DeckAnalysisDto> validateImportedDeck(@Valid @RequestBody ImportValidateRequest request) {
        return service.validateImportedDeck(request);
    }

    @Operation(summary = "Check a pasted decklist", description = "Reads a pasted list line by line and never refuses it for its content. For every non-blank line: its number and text, and either the card it matched (count, board, card id and name), the board a heading switched to, or a reason code (NOT_A_CARD_LINE, COUNT_NOT_VALID, NO_SUCH_CARD, UNKNOWN_HEADING, LINE_TOO_LONG for a line over 200 characters). With the format's rule problems and the statistics of the lines that matched. Saves nothing; works for a guest. Text over 20,000 characters is refused.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "The lines, the rule problems and the statistics",
                    content = @Content(schema = @Schema(implementation = ImportCheckDto.class))),
            @ApiResponse(responseCode = "400", description = "Deck text longer than 20,000 characters (DMD050)"),
            @ApiResponse(responseCode = "503", description = "MTG Library unavailable")
    })
    @PostMapping(path = {"/import/check"},
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ImportCheckDto> checkImport(@Valid @RequestBody ImportValidateRequest request) {
        return service.checkImport(request);
    }

    @Operation(summary = "Validate an imported deck text (plain text body)", description = "Same as POST /decks/import/validate but accepts a raw text/plain body — useful for pasting decklists without JSON escaping. Format travels as a query param.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Analysis computed successfully",
                    content = @Content(schema = @Schema(implementation = DeckAnalysisDto.class))),
            @ApiResponse(responseCode = "400", description = "Deck text longer than 20,000 characters (DMD050)"),
            @ApiResponse(responseCode = "422", description = "Import failed (per-line errors in response)",
                    content = @Content(schema = @Schema(implementation = DeckAnalysisDto.class))),
            @ApiResponse(responseCode = "503", description = "MTG Library unavailable",
                    content = @Content(schema = @Schema(implementation = DeckAnalysisDto.class)))
    })
    @PostMapping(path = {"/import/validate"},
            consumes = MediaType.TEXT_PLAIN_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<DeckAnalysisDto> validateImportedDeckFromText(
            @RequestParam Format format,
            @RequestBody String deckText) {
        return service.validateImportedDeck(new ImportValidateRequest(format, deckText));
    }
}
