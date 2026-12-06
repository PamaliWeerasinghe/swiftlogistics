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
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

@Component
public class SecurityAuthFilter implements GlobalFilter, Ordered {

    @Value("${security.enforce-token:true}")
    private boolean enforceToken;

    @Value("${security.jwt-secret:${JWT_SECRET:swift-local-dev-secret}}")
    private String jwtSecret;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest().mutate()
                .headers(headers -> {
                    headers.remove("X-Authenticated-User");
                    headers.remove("X-Authenticated-Role");
                })
                .build();
        ServerWebExchange sanitizedExchange = exchange.mutate().request(request).build();

        String path = request.getPath().value();
        String method = request.getMethod() == null ? "" : request.getMethod().name();

        if (HttpMethod.OPTIONS.matches(method)
                || path.equals("/api/auth")
                || path.startsWith("/api/auth/")) {
            return chain.filter(sanitizedExchange);
        }

        if (path.startsWith("/api/")) {
            String token = resolveToken(request);
            boolean streamRequiresAuth = path.equals("/api/tracking/stream");

            if ((enforceToken || streamRequiresAuth) && (token == null || token.isBlank())) {
                return reject(sanitizedExchange, HttpStatus.UNAUTHORIZED, "Missing auth token");
            }

            if (token != null && !token.isBlank()) {
                AuthController.TokenClaims claims = AuthController.validateToken(token, jwtSecret);
                if (claims == null) {
                    return reject(sanitizedExchange, HttpStatus.UNAUTHORIZED, "Invalid auth token");
                }

                String requiredRole = requiredRole(path);
                if (requiredRole != null && !requiredRole.equalsIgnoreCase(claims.role())) {
                    return reject(sanitizedExchange, HttpStatus.FORBIDDEN, "Insufficient role");
                }

                ServerHttpRequest mutated = request.mutate()
                        .header("X-Authenticated-Role", claims.role())
                        .header("X-Authenticated-User", claims.username())
                        .build();
                sanitizedExchange = sanitizedExchange.mutate().request(mutated).build();
            }
        }

        return chain.filter(sanitizedExchange);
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
                return URLDecoder.decode(keyValue[1], StandardCharsets.UTF_8);
            }
        }

        return null;
    }

    private String requiredRole(String path) {
        if (path.equals("/api/v1/orders")
                || path.startsWith("/api/v1/orders/")
                || path.equals("/api/orders")
                || path.startsWith("/api/orders/")
                || path.equals("/api/tracking")
                || path.startsWith("/api/tracking/")) {
            return "CLIENT";
        }
        if (path.equals("/api/driver") || path.startsWith("/api/driver/")) {
            return "DRIVER";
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
