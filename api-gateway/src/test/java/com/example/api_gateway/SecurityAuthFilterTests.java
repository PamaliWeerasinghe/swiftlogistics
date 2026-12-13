package com.example.api_gateway;

import com.example.api_gateway.controller.AuthController;
import com.example.api_gateway.filter.SecurityAuthFilter;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SecurityAuthFilterTests {
    private SecurityAuthFilter filter(boolean enforce) throws Exception {
        SecurityAuthFilter filter = new SecurityAuthFilter();
        Field enforceField = SecurityAuthFilter.class.getDeclaredField("enforceToken");
        enforceField.setAccessible(true); enforceField.set(filter, enforce);
        Field secretField = SecurityAuthFilter.class.getDeclaredField("jwtSecret");
        secretField.setAccessible(true); secretField.set(filter, "swift-local-dev-secret");
        return filter;
    }

    @Test
    void corsPreflightAndLocalVercelOriginsPassWithoutAuth() throws Exception {
        SecurityAuthFilter filter = filter(true);
        GatewayFilterChain chain = exchange -> Mono.empty();
        for (String origin : new String[]{"https://client.vercel.app", "http://localhost:5174"}) {
            MockServerWebExchange exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.options("/api/v1/orders")
                            .header(HttpHeaders.ORIGIN, origin)
                            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"));
            filter.filter(exchange, chain).block();
            assertEquals(200, exchange.getResponse().getStatusCode() == null ? 200 : exchange.getResponse().getStatusCode().value());
        }
    }

    @Test
    void missingTokenReturnsUnauthorized() throws Exception {
        SecurityAuthFilter filter = filter(true);
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/orders"));
        GatewayFilterChain chain = ignored -> Mono.empty();
        filter.filter(exchange, chain).block();
        assertEquals(401, exchange.getResponse().getStatusCode().value());
    }

    @Test
    void wrongRoleReturnsForbidden() throws Exception {
        SecurityAuthFilter filter = filter(true);
        String token = AuthController.createSignedToken("driver", "DRIVER", "swift-local-dev-secret", 30);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/orders").header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
        filter.filter(exchange, ignored -> Mono.empty()).block();
        assertEquals(403, exchange.getResponse().getStatusCode().value());
    }
}
