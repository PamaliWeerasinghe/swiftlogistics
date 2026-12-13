package com.example.cms_adapter;

import com.example.cms_adapter.dto.OrderDTO;
import com.example.cms_adapter.listener.CmsAdapterListener;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class CmsAdapterListenerTests {
    private void setUrl(CmsAdapterListener listener, String url) throws Exception {
        Field field = CmsAdapterListener.class.getDeclaredField("cmsSoapUrl");
        field.setAccessible(true);
        field.set(listener, url);
    }

    @Test
    void successfulCmsCallForwardsToWmsAndAcks() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/cms", exchange -> {
            exchange.sendResponseHeaders(200, 2);
            exchange.getResponseBody().write("OK".getBytes(StandardCharsets.UTF_8));
            exchange.close();
        });
        server.start();
        RabbitTemplate rabbit = mock(RabbitTemplate.class);
        Channel channel = mock(Channel.class);
        CmsAdapterListener listener = new CmsAdapterListener(rabbit, WebClient.builder().build());
        setUrl(listener, "http://localhost:" + server.getAddress().getPort() + "/cms");

        listener.getOrdersFromCmsQueue(new OrderDTO("ORD-1", "CLI-1", "Colombo"), channel, 21L, null);

        verify(rabbit).convertAndSend(eq("wms.adapter.queue"), any(OrderDTO.class));
        verify(channel).basicAck(21L, false);
        server.stop(0);
    }

    @Test
    void cmsFailureAtFinalAttemptPublishesNackWithoutAck() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/cms", exchange -> exchange.sendResponseHeaders(500, -1));
        server.start();
        RabbitTemplate rabbit = mock(RabbitTemplate.class);
        Channel channel = mock(Channel.class);
        CmsAdapterListener listener = new CmsAdapterListener(rabbit, WebClient.builder().build());
        setUrl(listener, "http://localhost:" + server.getAddress().getPort() + "/cms");

        listener.getOrdersFromCmsQueue(new OrderDTO("ORD-2", "CLI-1", "Colombo"), channel, 22L,
                List.of(Map.of("count", 3L)));

        verify(channel).basicNack(22L, false, false);
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
        server.stop(0);
    }
}
