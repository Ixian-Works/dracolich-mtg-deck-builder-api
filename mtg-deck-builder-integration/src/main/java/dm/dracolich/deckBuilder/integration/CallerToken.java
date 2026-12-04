package dm.dracolich.deckBuilder.integration;

import dm.dracolich.deckBuilder.dto.error.ErrorCodes;
import dm.dracolich.forge.error.ApiError;
import dm.dracolich.forge.exception.ResponseException;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;
import reactor.core.publisher.Mono;
import reactor.util.context.Context;

import java.util.List;

/**
 * The access token of the player whose request is being served. It travels in the request's reactive
 * context, so it is never kept, and one player's is never sent for another.
 */
public final class CallerToken {

    private static final Object KEY = CallerToken.class;

    private CallerToken() {
    }

    public static Context put(Context context, String token) {
        return context.put(KEY, token);
    }

    /** Puts the caller's token on a call. Without one there is no call: the answer is 401. */
    public static ExchangeFilterFunction forward() {
        return (request, next) -> Mono.deferContextual(context -> context.<String>getOrEmpty(KEY)
                .map(token -> next.exchange(ClientRequest.from(request)
                        .headers(headers -> headers.setBearerAuth(token))
                        .build()))
                .orElseGet(() -> Mono.error(new ResponseException(ErrorCodes.DMD034.getMessage(),
                        List.of(new ApiError(ErrorCodes.DMD034)), HttpStatus.UNAUTHORIZED))));
    }
}
