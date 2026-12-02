package dm.dracolich.deckBuilder.web.config;

import dm.dracolich.deckBuilder.core.service.DeckAiService;
import dm.dracolich.deckBuilder.dto.DeckAiResultDto;
import dm.dracolich.deckBuilder.integration.CallerToken;
import dm.dracolich.deckBuilder.web.controller.AiController;
import dm.dracolich.forge.controller.ControllerAdvice;
import dm.dracolich.forge.security.AnonCookieFilter;
import dm.dracolich.forge.security.JwtAuthenticationWebFilter;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.WebFilter;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The identity filters in the order the service runs them, in front of the real AI controller: what a
 * call made while serving the request carries.
 */
class CallerTokenFilterTest {

    private final List<String> sent = new CopyOnWriteArrayList<>();
    private final WebClient aiApi = WebClient.builder().filter(CallerToken.forward())
            .exchangeFunction(request -> {
                sent.add(request.headers().getFirst(HttpHeaders.AUTHORIZATION));
                return Mono.just(ClientResponse.create(HttpStatus.OK).build());
            }).build();

    private WebTestClient client() {
        SecurityConfig config = new SecurityConfig();
        Claims claims = Jwts.claims().subject("player").build();
        DeckAiService service = mock(DeckAiService.class);
        when(service.suggestForDeck("d")).thenReturn(aiApi.get().uri("http://ai-api/").retrieve().toBodilessEntity()
                .thenReturn(DeckAiResultDto.builder().summary("ok").build()));
        // Sorted by their own order, as Spring does with the service's filters.
        WebFilter[] filters = Stream.of(
                        config.anonCookieFilter(config.anonCookieSigner("a-test-cookie-secret-that-is-long-enough"),
                                Duration.ofHours(24), false),
                        new CallerTokenFilter(),
                        config.jwtFilter(token -> token.startsWith("good") ? Mono.just(claims)
                                : Mono.error(new IllegalArgumentException("bad token"))))
                .sorted(AnnotationAwareOrderComparator.INSTANCE)
                .toArray(WebFilter[]::new);
        return WebTestClient.bindToController(new AiController(service))
                .webFilter(filters)
                .controllerAdvice(new ControllerAdvice())
                .build();
    }

    private WebTestClient.ResponseSpec suggest(String authorization) {
        return client().post().uri("/ai/decks/d/suggest")
                .headers(h -> { if (authorization != null) h.set(HttpHeaders.AUTHORIZATION, authorization); })
                .exchange();
    }

    @Test
    void eachPlayersCallCarriesTheirOwnToken() {
        suggest("Bearer good-ana").expectStatus().isOk();
        suggest("Bearer good-ben").expectStatus().isOk();
        assertThat(sent).containsExactly("Bearer good-ana", "Bearer good-ben");
    }

    @Test
    void aGuestAndABadTokenMakeNoCall() {
        suggest(null).expectStatus().isUnauthorized();
        suggest("Bearer bad").expectStatus().isUnauthorized();
        assertThat(sent).isEmpty();
    }

    /** Before forge's filter it would not know the player, and no call would carry a token. */
    @Test
    void itComesBetweenForgesTwoFilters() {
        assertThat(new CallerTokenFilter().getOrder())
                .isGreaterThan(JwtAuthenticationWebFilter.ORDER)
                .isLessThan(AnonCookieFilter.ORDER);
    }
}
