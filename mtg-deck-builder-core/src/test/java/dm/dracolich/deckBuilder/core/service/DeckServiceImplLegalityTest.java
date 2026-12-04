package dm.dracolich.deckBuilder.core.service;

import dm.dracolich.deckBuilder.core.mapper.DeckMapper;
import dm.dracolich.deckBuilder.core.validation.FormatRuleSetRegistry;
import dm.dracolich.deckBuilder.data.entity.DeckCardEntity;
import dm.dracolich.deckBuilder.data.entity.DeckEntity;
import dm.dracolich.deckBuilder.data.repository.DeckRepository;
import dm.dracolich.deckBuilder.data.repository.FavoriteRepository;
import dm.dracolich.deckBuilder.dto.CardRequest;
import dm.dracolich.deckBuilder.dto.DeckValidationDto;
import dm.dracolich.deckBuilder.dto.ImportValidateRequest;
import dm.dracolich.deckBuilder.dto.ValidateDeckRequest;
import dm.dracolich.deckBuilder.dto.ValidationViolationDto;
import dm.dracolich.deckBuilder.dto.enums.CardCategory;
import dm.dracolich.deckBuilder.dto.enums.UncheckedReason;
import dm.dracolich.deckBuilder.dto.enums.ValidationSeverity;
import dm.dracolich.deckBuilder.dto.enums.Visibility;
import dm.dracolich.deckBuilder.integration.DracolichMtgLibraryClient;
import dm.dracolich.forge.exception.ResponseException;
import dm.dracolich.forge.security.Principal;
import dm.dracolich.mtgLibrary.dto.CardDto;
import dm.dracolich.mtgLibrary.dto.CardFaceDto;
import dm.dracolich.mtgLibrary.dto.records.CardIdentifier;
import dm.dracolich.mtgLibrary.dto.GameplayPropertyDto;
import dm.dracolich.mtgLibrary.dto.enums.Format;
import dm.dracolich.mtgLibrary.dto.enums.Legality;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The legality check reads the library when a deck is validated, and a library that is down doesn't stop it. */
class DeckServiceImplLegalityTest {

    private final DeckRepository decks = mock(DeckRepository.class);
    private final DracolichMtgLibraryClient library = mock(DracolichMtgLibraryClient.class);
    private final DeckServiceImpl service = new DeckServiceImpl(decks, mock(FavoriteRepository.class),
            mock(DeckMapper.class), library, new FormatRuleSetRegistry());

    private static CardDto mox() {
        GameplayPropertyDto gameplay = new GameplayPropertyDto();
        gameplay.setManaValue(0.0);
        CardFaceDto face = new CardFaceDto();
        face.setGameplayProperty(gameplay);
        face.setFullType("Artifact");
        CardDto card = new CardDto();
        card.setId("mox");
        card.setName("Mox Opal");
        card.setDefaultFace(face);
        card.setLegalities(Map.of(Format.MODERN, Legality.BANNED));
        return card;
    }

    private DeckValidationDto validateSavedDeck() {
        DeckEntity deck = DeckEntity.builder().id("d").format(Format.MODERN).visibility(Visibility.PUBLIC)
                .cards(List.of(
                        DeckCardEntity.builder().cardId("mox").name("Mox Opal").count(1).cardCategory(CardCategory.MAINBOARD).build(),
                        DeckCardEntity.builder().cardId("m").name("Mountain").count(59).cardCategory(CardCategory.MAINBOARD).build()))
                .build();
        when(decks.findById("d")).thenReturn(Mono.just(deck));
        return service.fetchDeckValidation("d")
                .contextWrite(ReactiveSecurityContextHolder.withAuthentication(
                        new TestingAuthenticationToken(Principal.anon("a"), null))).block();
    }

    @Test
    void aSavedModernDeckWithABannedCardReportsItByName() {
        CardDto mountain = new CardDto();
        mountain.setId("m");
        mountain.setLegalities(Map.of(Format.MODERN, Legality.LEGAL));
        when(library.resolveCards(anyList())).thenReturn(Mono.just(List.of(mox(), mountain)));

        DeckValidationDto validation = validateSavedDeck();
        assertThat(validation.valid()).isFalse();
        assertThat(validation.violations()).singleElement().satisfies(v -> {
            assertThat(v.rule()).isEqualTo("banned");
            assertThat(v.cardName()).isEqualTo("Mox Opal");
        });
    }

    @Test
    void withTheLibraryDownTheRestIsCheckedAndAWarningSaysWhatWasNot() {
        when(library.resolveCards(anyList()))
                .thenReturn(Mono.error(new ResponseException("down", List.of(), HttpStatus.SERVICE_UNAVAILABLE)));
        DeckValidationDto validation = validateSavedDeck();
        assertThat(validation.valid()).isTrue();
        assertThat(validation.violations()).singleElement().satisfies(v -> {
            assertThat(v.rule()).isEqualTo("legality_unknown");
            assertThat(v.unchecked().all()).isTrue();
            assertThat(v.unchecked().reason()).isEqualTo(UncheckedReason.LIBRARY_UNAVAILABLE);
        });
        // The names the app reads them by; a violation about anything else has no such field.
        JsonMapper json = JsonMapper.builder().build();
        assertThat(json.writeValueAsString(validation.violations().get(0)))
                .contains("\"unchecked\":{\"all\":true,\"count\":2,\"card_names\":[\"Mox Opal\",\"Mountain\"],\"reason\":\"LIBRARY_UNAVAILABLE\"}");
        assertThat(json.writeValueAsString(new ValidationViolationDto("banned", "m", "c", ValidationSeverity.ERROR)))
                .doesNotContain("unchecked");
    }

    @Test
    void aPastedListIsCheckedWithTheCardsItAlreadyFetched() {
        when(library.resolveCards(anyList())).thenReturn(Mono.just(List.of(mox())));
        var analysis = service.validateImportedDeck(new ImportValidateRequest(Format.MODERN, "1 Mox Opal")).block();
        assertThat(analysis.validation().violations()).extracting(ValidationViolationDto::rule).contains("banned");
        verify(library, times(1)).resolveCards(anyList());
    }

    @Test
    void theLineByLineCheckHasTheLegalityToo() {
        when(library.resolveCards(anyList())).thenReturn(Mono.just(Arrays.asList(mox(), null)));
        var check = service.checkImport(new ImportValidateRequest(Format.MODERN, "1 Mox Opal\n1 Not A Card")).block();
        assertThat(check.validation().violations()).extracting(ValidationViolationDto::rule)
                .contains("banned").doesNotContain("legality_unknown");
        verify(library, times(1)).resolveCards(anyList());
    }

    @Test
    void aSavedCommanderDeckIsToldThatItsCommandersCannotBeTogether() {
        CardDto krenko = commander("Krenko, Mob Boss");
        CardDto purphoros = commander("Purphoros, God of the Forge");
        when(library.resolveCards(anyList())).thenReturn(Mono.just(List.of(krenko, purphoros)));
        when(decks.findById("d")).thenReturn(Mono.just(DeckEntity.builder().id("d").format(Format.COMMANDER)
                .visibility(Visibility.PUBLIC).commander(List.of(
                        DeckCardEntity.builder().cardId(krenko.getId()).name(krenko.getName()).build(),
                        DeckCardEntity.builder().cardId(purphoros.getId()).name(purphoros.getName()).build())).build()));

        DeckValidationDto validation = service.fetchDeckValidation("d")
                .contextWrite(ReactiveSecurityContextHolder.withAuthentication(
                        new TestingAuthenticationToken(Principal.anon("a"), null))).block();

        assertThat(validation.violations()).extracting(ValidationViolationDto::rule).contains("commander_pair");
    }

    private static CardDto commander(String name) {
        CardDto card = new CardDto();
        card.setId(name);
        card.setName(name);
        card.setCanBeCommander(true);
        card.setPairings(Set.of());
        card.setLegalities(Map.of(Format.COMMANDER, Legality.LEGAL));
        return card;
    }

    @Test
    void anUnsavedDecksCommanderIsCheckedToo() {
        CardDto mountain = new CardDto();
        mountain.setId("m");
        mountain.setName("Mountain");
        mountain.setDefaultFace(mox().getDefaultFace());
        mountain.setLegalities(Map.of(Format.MODERN, Legality.LEGAL));
        Map<String, CardDto> known = Map.of("mox", mox(), "m", mountain);
        when(library.resolveCards(anyList())).thenAnswer(call -> Mono.just(call.<List<CardIdentifier>>getArgument(0)
                .stream().map(card -> known.get(card.id())).toList()));

        var analysis = service.validateUnsavedDeck(new ValidateDeckRequest(Format.MODERN,
                new CardRequest("mox", null, 1), Set.of(new CardRequest("m", CardCategory.MAINBOARD, 1)))).block();

        assertThat(analysis.validation().violations())
                .anySatisfy(v -> {
                    assertThat(v.rule()).isEqualTo("banned");
                    assertThat(v.cardName()).isEqualTo("Mox Opal");
                });
        assertThat(analysis.stats().cardCount()).isEqualTo(2);
    }
}
