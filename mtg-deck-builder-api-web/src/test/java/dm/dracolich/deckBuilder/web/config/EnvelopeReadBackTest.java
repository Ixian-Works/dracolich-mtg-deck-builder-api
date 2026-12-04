package dm.dracolich.deckBuilder.web.config;

import dm.dracolich.deckBuilder.core.service.DeckService;
import dm.dracolich.deckBuilder.integration.CallerToken;
import dm.dracolich.deckBuilder.integration.config.AiApiConfig;
import dm.dracolich.deckBuilder.integration.config.MtgLibraryConfig;
import dm.dracolich.deckBuilder.web.controller.DeckController;
import dm.dracolich.forge.controller.ControllerAdvice;
import dm.dracolich.forge.response.DmdResponse;
import dm.dracolich.forge.security.JwtTokenValidator;
import io.jsonwebtoken.ExpiredJwtException;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.reactive.server.EntityExchangeResult;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * A failure written by forge, read back by this service's own clients, the ones it calls the library and
 * the assistant's service with. Up to forge 8.1.3 neither read right. A failure read as a success, because
 * the envelope's {@code payload} setter also set {@code success}. A bad token's 401 was written by hand,
 * with no error code and a status Jackson 3 doesn't read back, so it couldn't be read at all.
 */
class EnvelopeReadBackTest {

    private static final ParameterizedTypeReference<DmdResponse<Object>> ENVELOPE = new ParameterizedTypeReference<>() { };

    /** The deck controller behind forge's token filter and controller advice, as this service has them. */
    private final WebTestClient service = WebTestClient
            .bindToController(new DeckController(mock(DeckService.class), new SecurityConfig().anonCookieSigner(
                    "a-test-cookie-secret-that-is-long-enough")))
            .webFilter(new SecurityConfig().jwtFilter(
                    (JwtTokenValidator) token -> Mono.error(new ExpiredJwtException(null, null, "JWT expired"))))
            .controllerAdvice(new ControllerAdvice())
            .build();

    /** This service's two clients, each answered with `body` instead of going out. */
    private static List<WebClient> clientsAnswering(HttpStatus status, byte[] body) {
        AiApiConfig ai = new AiApiConfig();
        ReflectionTestUtils.setField(ai, "baseUrl", "http://ai.invalid");
        MtgLibraryConfig library = new MtgLibraryConfig();
        ReflectionTestUtils.setField(library, "baseUrl", "http://library.invalid");
        ReflectionTestUtils.setField(library, "connectTimeout", Duration.ofSeconds(1));
        ReflectionTestUtils.setField(library, "responseTimeout", Duration.ofSeconds(1));

        return List.of(ai.aiApiWebClient(), library.mtgLibraryWebClient()).stream()
                .map(client -> client.mutate()
                        .exchangeFunction(request -> Mono.just(ClientResponse.create(status)
                                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                                .body(new String(body, java.nio.charset.StandardCharsets.UTF_8))
                                .build()))
                        .build())
                .toList();
    }

    /** Read as a player's request reads it: the client for the assistant's service calls only with a player's token. */
    private static DmdResponse<Object> readBack(WebClient client) {
        return client.get().uri("/anything").exchangeToMono(response -> response.bodyToMono(ENVELOPE))
                .contextWrite(context -> CallerToken.put(context, "a-token"))
                .block();
    }

    @Test
    void aBadTokensAnswerReadsAsAFailureWithDmd055() {
        EntityExchangeResult<byte[]> answer = service.get().uri("/decks/deck-1")
                .header(HttpHeaders.AUTHORIZATION, "Bearer an.expired.token")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody().returnResult();

        for (WebClient client : clientsAnswering(HttpStatus.UNAUTHORIZED, answer.getResponseBodyContent())) {
            DmdResponse<Object> envelope = readBack(client);
            assertThat(envelope.getSuccess()).isFalse();
            assertThat(envelope.getHttpStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(envelope.getErrors()).extracting(e -> e.getError()).containsExactly("DMD055");
        }
    }

    @Test
    void aFailureFromTheControllerAdviceReadsAsAFailure() {
        EntityExchangeResult<byte[]> answer = service.post().uri("/decks/")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{ this is not json")
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody().returnResult();

        for (WebClient client : clientsAnswering(HttpStatus.BAD_REQUEST, answer.getResponseBodyContent())) {
            DmdResponse<Object> envelope = readBack(client);
            assertThat(envelope.getSuccess()).isFalse();
            assertThat(envelope.getErrors()).extracting(e -> e.getError()).containsExactly("DMD043");
        }
    }
}
