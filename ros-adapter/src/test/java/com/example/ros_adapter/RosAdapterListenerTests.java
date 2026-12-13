package com.example.ros_adapter;

import com.example.ros_adapter.dto.OrderDTO;
import com.example.ros_adapter.listener.RosAdapterListener;
import com.rabbitmq.client.Channel;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.web.reactive.function.client.WebClient;

import java.lang.reflect.Field;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class RosAdapterListenerTests {
    private void setField(RosAdapterListener listener, String name, Object value) throws Exception {
        Field field = RosAdapterListener.class.getDeclaredField(name); field.setAccessible(true); field.set(listener, value);
    }

    @Test
    void successfulRosCallSendsManifestAndAcks() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        AtomicReference<String> apiKey = new AtomicReference<>();
        server.createContext("/optimize", exchange -> {
            apiKey.set(exchange.getRequestHeaders().getFirst("X-API-Key"));
            byte[] body = "{\"routeId\":\"RT-1\",\"assignedVehicle\":\"VAN-CMB-01\",\"estimatedDistanceKm\":5.2,\"estimatedEtaMinutes\":20}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body); exchange.close();
        }); server.start();
        RabbitTemplate rabbit = mock(RabbitTemplate.class); Channel channel = mock(Channel.class);
        RosAdapterListener listener = new RosAdapterListener(rabbit, WebClient.builder().build());
        setField(listener, "rosApiUrl", "http://localhost:" + server.getAddress().getPort() + "/optimize");
        setField(listener, "rosApiKey", "test-api-key");

        listener.handleRouteOptimization(new OrderDTO("ORD-1", "CLI-1", "Colombo"), channel, 41L, null);

        verify(rabbit).convertAndSend(eq("driver.dispatch.queue"), anyMap());
        verify(channel).basicAck(41L, false);
        org.junit.jupiter.api.Assertions.assertEquals("test-api-key", apiKey.get());
        server.stop(0);
    }

    @Test
    void rosNon2xxAtFinalAttemptNacksWithoutAck() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/optimize", exchange -> exchange.sendResponseHeaders(503, -1)); server.start();
        RabbitTemplate rabbit = mock(RabbitTemplate.class); Channel channel = mock(Channel.class);
        RosAdapterListener listener = new RosAdapterListener(rabbit, WebClient.builder().build());
        setField(listener, "rosApiUrl", "http://localhost:" + server.getAddress().getPort() + "/optimize");
        setField(listener, "rosApiKey", "test-api-key");

        listener.handleRouteOptimization(new OrderDTO("ORD-2", "CLI-1", "Colombo"), channel, 42L,
                List.of(Map.of("count", 3L)));

        verify(channel).basicNack(42L, false, false);
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
        server.stop(0);
    }
}
