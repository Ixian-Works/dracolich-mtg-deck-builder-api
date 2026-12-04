package dm.dracolich.deckBuilder.web.config;

import dm.dracolich.deckBuilder.integration.CallerToken;
import dm.dracolich.forge.security.JwtAuthenticationWebFilter;
import dm.dracolich.forge.security.Principal;
import dm.dracolich.forge.security.ReactiveSecurityContextUtil;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Keeps the caller's access token for the calls this request makes to ai-api. Only a token that
 * forge's filter has accepted, so it comes right after it and before guests get their cookie.
 */
@Component
public class CallerTokenFilter implements WebFilter, Ordered {

    private static final String BEARER = "Bearer ";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String header = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER)) {
            return chain.filter(exchange);
        }
        return ReactiveSecurityContextUtil.getPrincipal()
                .filter(Principal::isUser)
                .hasElement()
                .flatMap(accepted -> accepted
                        ? chain.filter(exchange).contextWrite(
                                context -> CallerToken.put(context, header.substring(BEARER.length())))
                        : chain.filter(exchange));
    }

    @Override
    public int getOrder() {
        return JwtAuthenticationWebFilter.ORDER + 1;
    }
}
