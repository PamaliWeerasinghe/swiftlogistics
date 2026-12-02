package com.example.api_gateway.filter;

import com.example.api_gateway.controller.AuthController;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.URI;

@Component
public class SecurityAuthFilter implements GlobalFilter, Ordered {

    @Value("${security.enforce-token:false}")
    private boolean enforceToken;

    @Value("${security.jwt-secret:swift-local-dev-secret}")
    private String jwtSecret;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getPath().value();
        String method = request.getMethod() == null ? "" : request.getMethod().name();

        if (HttpMethod.OPTIONS.matches(method) || path.startsWith("/api/auth/") || path.equals("/api/tracking/stream")) {
            return chain.filter(exchange);
        }

        if (path.startsWith("/api/")) {
            String token = resolveToken(request);
            if (enforceToken && (token == null || token.isBlank())) {
                return reject(exchange, HttpStatus.UNAUTHORIZED, "Missing auth token");
            }

            if (token != null && !token.isBlank()) {
                AuthController.TokenClaims claims = AuthController.validateToken(token, jwtSecret);
                if (claims == null) {
                    return reject(exchange, HttpStatus.UNAUTHORIZED, "Invalid auth token");
                }

                ServerHttpRequest mutated = request.mutate()
                        .header("X-Authenticated-Role", claims.role())
                        .header("X-Authenticated-User", claims.username())
                        .build();
                exchange = exchange.mutate().request(mutated).build();
            }

            if (!enforceToken) {
                String roleHeader = request.getHeaders().getFirst("X-Authenticated-Role");
                if (roleHeader != null && !roleHeader.isBlank()) {
                    ServerHttpRequest mutated = request.mutate().header("X-Authenticated-Role", roleHeader).build();
                    exchange = exchange.mutate().request(mutated).build();
                }
            }
        }

        return chain.filter(exchange);
    }

    private String resolveToken(ServerHttpRequest request) {
        String authorization = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authorization != null && authorization.startsWith("Bearer ")) {
            return authorization.substring(7).trim();
        }

        String headerToken = request.getHeaders().getFirst("X-Swift-Token");
        if (headerToken != null && !headerToken.isBlank()) {
            return headerToken;
        }

        URI uri = request.getURI();
        String query = uri.getQuery();
        if (query == null || query.isBlank()) {
            return null;
        }

        for (String pair : query.split("&")) {
            String[] keyValue = pair.split("=", 2);
            if (keyValue.length == 2 && "token".equalsIgnoreCase(keyValue[0])) {
                return keyValue[1];
            }
        }

        return null;
    }

    private Mono<Void> reject(ServerWebExchange exchange, HttpStatus status, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().add("Content-Type", "application/json");
        byte[] payload = ("{\"error\":\"" + message + "\"}").getBytes();
        return response.writeWith(Mono.just(response.bufferFactory().wrap(payload)));
    }

    @Override
    public int getOrder() {
        return -100;
    }
}
