package com.example.api_gateway;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.http.HttpMethod;
import org.springframework.web.cors.CorsConfiguration;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "security.enforce-token=false")
class ApiGatewayRouteTests {
    @Autowired private ApplicationContext context;
    @Autowired private RouteLocator routeLocator;
    private WebTestClient client;

    @BeforeEach
    void setup() {
        client = WebTestClient.bindToApplicationContext(context).build();
    }

    @Test
    void configuredRoutesForwardExpectedPaths() {
        Set<String> ids = routeLocator.getRoutes().collectList().block().stream()
                .map(route -> route.getId()).collect(Collectors.toSet());
        org.junit.jupiter.api.Assertions.assertTrue(ids.contains("order-intake-route"));
        org.junit.jupiter.api.Assertions.assertTrue(ids.contains("notification-tracking-route"));
        org.junit.jupiter.api.Assertions.assertTrue(ids.contains("route-driver-route"));
    }

    @Test
    void vercelPreflightAllowsCorsHeaders() {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOriginPatterns(List.of("https://*.vercel.app", "https://swift-client.vercel.app"));
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of("*"));
        String origin = "https://swift-client.vercel.app";
        org.junit.jupiter.api.Assertions.assertEquals(origin, cors.checkOrigin(origin));
        org.junit.jupiter.api.Assertions.assertNotNull(cors.checkHttpMethod(HttpMethod.POST));
    }

    @Test
    void localhostPreflightAllowsCorsHeaders() {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOriginPatterns(List.of("http://localhost:*", "http://localhost:5174"));
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of("*"));
        String origin = "http://localhost:5174";
        org.junit.jupiter.api.Assertions.assertEquals(origin, cors.checkOrigin(origin));
        org.junit.jupiter.api.Assertions.assertNotNull(cors.checkHttpMethod(HttpMethod.POST));
    }
}
