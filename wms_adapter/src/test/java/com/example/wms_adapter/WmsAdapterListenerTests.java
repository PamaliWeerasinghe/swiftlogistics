package com.example.wms_adapter;

import com.example.wms_adapter.dto.OrderDTO;
import com.example.wms_adapter.listener.WmsAdapterListener;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.lang.reflect.Field;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class WmsAdapterListenerTests {
    private void configure(WmsAdapterListener listener, String host, int port) throws Exception {
        Field hostField = WmsAdapterListener.class.getDeclaredField("wmsTcpHost");
        hostField.setAccessible(true); hostField.set(listener, host);
        Field portField = WmsAdapterListener.class.getDeclaredField("wmsTcpPort");
        portField.setAccessible(true); portField.set(listener, port);
    }

    @Test
    void successfulWmsCallForwardsToRosAndAcks() throws Exception {
        ServerSocket server = new ServerSocket(0);
        Thread mockWms = new Thread(() -> {
            try (Socket socket = server.accept(); BufferedReader r = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                 BufferedWriter w = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))) {
                r.readLine(); w.write("ACK|ALLOCATED\n"); w.flush();
            } catch (Exception ignored) {}
        });
        mockWms.start();
        RabbitTemplate rabbit = mock(RabbitTemplate.class);
        Channel channel = mock(Channel.class);
        WmsAdapterListener listener = new WmsAdapterListener();
        java.lang.reflect.Field rabbitField = WmsAdapterListener.class.getDeclaredField("rabbitTemplate");
        rabbitField.setAccessible(true); rabbitField.set(listener, rabbit);
        configure(listener, "127.0.0.1", server.getLocalPort());

        listener.processWarehouseOrder(new OrderDTO("ORD-1", "CLI-1", "Colombo"), channel, 31L, null);

        verify(rabbit).convertAndSend(eq("ros.adapter.queue"), any(OrderDTO.class));
        verify(channel).basicAck(31L, false);
        mockWms.join(); server.close();
    }

    @Test
    void wmsErrorAtFinalAttemptNacksWithoutAck() throws Exception {
        ServerSocket server = new ServerSocket(0);
        Thread mockWms = new Thread(() -> {
            try (Socket socket = server.accept(); BufferedReader r = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                 BufferedWriter w = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))) {
                r.readLine(); w.write("ERR|NO_STOCK\n"); w.flush();
            } catch (Exception ignored) {}
        });
        mockWms.start();
        RabbitTemplate rabbit = mock(RabbitTemplate.class);
        Channel channel = mock(Channel.class);
        WmsAdapterListener listener = new WmsAdapterListener();
        java.lang.reflect.Field rabbitField = WmsAdapterListener.class.getDeclaredField("rabbitTemplate");
        rabbitField.setAccessible(true); rabbitField.set(listener, rabbit);
        configure(listener, "127.0.0.1", server.getLocalPort());

        listener.processWarehouseOrder(new OrderDTO("ORD-2", "CLI-1", "Colombo"), channel, 32L,
                List.of(Map.of("count", 3L)));

        verify(channel).basicNack(32L, false, false);
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
        mockWms.join(); server.close();
    }
}
