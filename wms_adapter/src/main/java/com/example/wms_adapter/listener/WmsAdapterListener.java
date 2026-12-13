package com.example.wms_adapter.listener;

import com.example.wms_adapter.config.RabbitMQConfig;
import com.example.wms_adapter.dto.OrderDTO;
import com.rabbitmq.client.Channel;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

@Component
public class WmsAdapterListener {

    private static final String WMS_ADAPTER_QUEUE = "wms.adapter.queue";
    @org.springframework.beans.factory.annotation.Value("${wms.tcp.host:localhost}")
    private String wmsTcpHost;

    @org.springframework.beans.factory.annotation.Value("${wms.tcp.port:9090}")
    private int wmsTcpPort;
    private static final int SOCKET_TIMEOUT_MS = 3000;
    private static final int MAX_ATTEMPTS = 3;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    public void processWarehouseOrder(OrderDTO orderDTO, Channel channel, long tag) throws IOException {
        processWarehouseOrder(orderDTO, channel, tag, null);
    }

    public static String formatDispatchCommand(OrderDTO orderDTO) {
        if (orderDTO == null || isBlank(orderDTO.getOrderId()) || isBlank(orderDTO.getClientId()) || isBlank(orderDTO.getAddress())) {
            throw new IllegalArgumentException("orderId, clientId, and address are required");
        }
        return "WMS_DISPATCH|" + orderDTO.getOrderId() + "|" + orderDTO.getClientId() + "|1|" + orderDTO.getAddress() + "\n";
    }

    public static String parseResponse(String response) {
        if (response == null || response.isBlank()) throw new IllegalArgumentException("WMS returned an empty response");
        if (response.startsWith("ACK|")) return response.substring(4);
        if (response.startsWith("ERR|")) throw new IllegalArgumentException("WMS rejected dispatch: " + response);
        throw new IllegalArgumentException("Unexpected WMS response: " + response);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    @RabbitListener(queues = WMS_ADAPTER_QUEUE)
    public void processWarehouseOrder(OrderDTO orderDTO, Channel channel,
                                      @Header(AmqpHeaders.DELIVERY_TAG) long tag,
                                      @Header(name = "x-death", required = false) List<Map<String, Object>> xDeath) throws IOException {
        System.out.println("\n📦 [WMS ADAPTER] Picked up Order: " + orderDTO.getOrderId() + " from Queue.");

        try (Socket socket = new Socket()) {
            socket.connect(new java.net.InetSocketAddress(wmsTcpHost, wmsTcpPort), SOCKET_TIMEOUT_MS);
            socket.setSoTimeout(SOCKET_TIMEOUT_MS);

            try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
                 BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {

            String dispatchCommand = formatDispatchCommand(orderDTO);
            System.out.println("🔌 [WMS ADAPTER] Sending dispatch to WMS TCP socket at " + wmsTcpHost + ":" + wmsTcpPort);

            writer.write(dispatchCommand);
            writer.flush();

            String response = reader.readLine();
            System.out.println("✔ [WMS ADAPTER] Mock warehouse response: " + response);

            if (response != null && response.startsWith("ACK|")) {
                rabbitTemplate.convertAndSend(RabbitMQConfig.ORDER_TRACKING_QUEUE, Map.of(
                        "orderId", orderDTO.getOrderId(),
                        "clientId", orderDTO.getClientId(),
                        "address", orderDTO.getAddress(),
                        "stage", "WMS_ALLOCATED",
                        "details", "Warehouse allocated order for pick and dispatch",
                        "eventType", "WMS_ALLOCATED"
                ));

                rabbitTemplate.convertAndSend(RabbitMQConfig.ROS_ADAPTER_QUEUE, orderDTO);
                System.out.println("➡️ [WMS ADAPTER] Forwarded Order " + orderDTO.getOrderId() + " to ros.adapter.queue");

                channel.basicAck(tag, false);
                System.out.println("🎉 [WMS ADAPTER] RabbitMQ ACK sent. Handed off to ROS stage!");
                return;
            }

            if (response != null && response.startsWith("ERR|")) {
                throw new IOException("WMS rejected dispatch: " + response);
            }

            throw new IOException("WMS protocol error: empty or unexpected response: " + response);

            }
        } catch (IOException e) {
            String orderId = orderDTO.getOrderId();
            int attempt = getAttempt(xDeath);
            String reason = "WMS socket failure: " + e.getMessage();

            if (attempt < MAX_ATTEMPTS) {
                System.out.println("⚠️ [WMS ADAPTER] Retry " + (attempt + 1) + " for order " + orderId + " after temporary failure.");
                rabbitTemplate.convertAndSend(RabbitMQConfig.WMS_RETRY_QUEUE, orderDTO);
                channel.basicNack(tag, false, false);
                return;
            }

            publishCompensation(orderDTO, "WMS", reason);
            channel.basicNack(tag, false, false);
        }
    }

    private int getAttempt(List<Map<String, Object>> xDeath) {
        if (xDeath == null) {
            return 1;
        }
        long retries = 0;
        for (Map<String, Object> death : xDeath) {
            Object count = death.get("count");
            if (count instanceof Number number) {
                retries += number.longValue();
            }
        }
        return (int) retries + 1;
    }

    private void publishCompensation(OrderDTO orderDTO, String failedStage, String reason) {
        Map<String, Object> compensation = Map.of(
                "orderId", orderDTO.getOrderId(),
                "clientId", orderDTO.getClientId(),
                "failedStage", failedStage,
                "reason", reason
        );

        rabbitTemplate.convertAndSend(RabbitMQConfig.ORDER_COMPENSATION_QUEUE, compensation);
        rabbitTemplate.convertAndSend(RabbitMQConfig.ORDER_TRACKING_QUEUE, Map.of(
                "orderId", orderDTO.getOrderId(),
                "clientId", orderDTO.getClientId(),
                "stage", "FAILED_ATTEMPT",
                "details", "WMS failure: " + reason,
                "eventType", "FAILED_ATTEMPT"
        ));
    }
}