package com.example.order_processing.listener;

import com.example.order_processing.config.RabbitMQConfig;
import com.example.order_processing.dto.OrderDTO;
import com.rabbitmq.client.Channel;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Component
public class OrderProcessListener {

    private static final String order_intake_queue = "order.intake.queue";
    private static final String cms_adapter_queue = "cms.adapter.queue";
    private static final String trackingQueue = "order.tracking.queue";
    private static final int MAX_ATTEMPTS = 3;
    private final WebClient webClient = WebClient.builder().build();

    private final RabbitTemplate rabbitTemplate;

    @org.springframework.beans.factory.annotation.Value("${cms.url:http://localhost:8080}")
    private String cmsUrl;

    @org.springframework.beans.factory.annotation.Value("${wms.tcp.host:localhost}")
    private String wmsTcpHost;

    @Autowired
    public OrderProcessListener(RabbitTemplate rabbitTemplate){
        this.rabbitTemplate = rabbitTemplate;
    }

    public void orderListener(OrderDTO orderDTO, Channel channel, long tag) throws IOException {
        orderListener(orderDTO, channel, tag, null);
    }

    @RabbitListener(queues = order_intake_queue)
    public void orderListener(OrderDTO orderDTO, Channel channel,
                              @Header(AmqpHeaders.DELIVERY_TAG) long tag,
                              @Header(name = "x-death", required = false) List<Map<String, Object>> xDeath) throws IOException {
        if (orderDTO == null) {
            channel.basicNack(tag, false, false);
            return;
        }
        System.out.println("\n [ORDER LISTENER] Grabbed Order: "+ orderDTO.getOrderId());
        try {
            rabbitTemplate.convertAndSend(cms_adapter_queue, orderDTO);
            channel.basicAck(tag, false);
            System.out.println("Handed over to cms.adapter.queue");
        } catch (Exception e) {
            int attempt = getAttempt(xDeath);
            if (attempt < MAX_ATTEMPTS) {
                rabbitTemplate.convertAndSend(RabbitMQConfig.ORDER_INTAKE_RETRY_QUEUE, orderDTO);
                channel.basicNack(tag, false, false);
                return;
            }

            String reason = "Failed to send order to CMS: " + e.getMessage();
            Map<String, Object> failure = Map.of(
                    "orderId", orderDTO.getOrderId(),
                    "clientId", orderDTO.getClientId(),
                    "failedStage", "CMS",
                    "reason", reason
            );
            rabbitTemplate.convertAndSend(RabbitMQConfig.ORDER_COMPENSATION_QUEUE, failure);
            rabbitTemplate.convertAndSend(trackingQueue, Map.of(
                    "orderId", orderDTO.getOrderId(),
                    "clientId", orderDTO.getClientId(),
                    "stage", "FAILED_ATTEMPT",
                    "details", reason,
                    "eventType", "FAILED_ATTEMPT"
            ));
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

    private void compensateCmsContract(String orderId, String clientId, String reason) {
        webClient.post()
                .uri(cmsUrl + "/api/mock-cms/compensate/" + orderId)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("orderId", orderId, "clientId", clientId, "reason", reason))
                .retrieve()
                .toBodilessEntity()
                .block(Duration.ofSeconds(5));
    }

    private void cancelWmsAllocation(String orderId) throws IOException {
        try (Socket socket = new Socket(wmsTcpHost, 9090);
             BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))) {
            socket.setSoTimeout(3000);
            writer.write("WMS_CANCEL|" + orderId + "\n");
            writer.flush();
        }
    }

    @RabbitListener(queues = RabbitMQConfig.ORDER_COMPENSATION_QUEUE)
    public void handleCompensation(Map<String, Object> compensation, Channel channel, @Header(AmqpHeaders.DELIVERY_TAG) long tag) throws IOException {
        String orderId = String.valueOf(compensation.getOrDefault("orderId", "UNKNOWN"));
        String clientId = String.valueOf(compensation.getOrDefault("clientId", "UNKNOWN"));
        String failedStage = String.valueOf(compensation.getOrDefault("failedStage", "UNKNOWN"));
        String reason = String.valueOf(compensation.getOrDefault("reason", "Unknown failure"));

        try {
            String message;

            if ("WMS".equals(failedStage)) {
                compensateCmsContract(orderId, clientId, reason);
                message = "CMS contract rolled back after WMS failure for order " + orderId
                        + "; no WMS allocation was rolled back because allocation failed.";
            } else if ("ROS".equals(failedStage)) {
                compensateCmsContract(orderId, clientId, reason);
                cancelWmsAllocation(orderId);
                message = "CMS contract and WMS allocation rolled back after ROS failure for order " + orderId + ".";
            } else if ("CMS".equals(failedStage)) {
                message = "CMS failure recorded for order " + orderId
                        + "; no CMS contract or WMS allocation existed to roll back.";
            } else {
                message = "Saga compensation completed for order " + orderId
                        + " after failure in " + failedStage + "; no external rollback was claimed.";
            }

            rabbitTemplate.convertAndSend(trackingQueue, Map.of(
                    "orderId", orderId,
                    "clientId", clientId,
                    "stage", "ROLLED_BACK",
                    "details", message,
                    "eventType", "ROLLED_BACK"
            ));

            channel.basicAck(tag, false);
        } catch (Exception e) {
            System.err.println("❌ [ORDER LISTENER] Compensation failed: " + e.getMessage());
            Map<String, Object> failedCompensation = Map.of(
                    "orderId", orderId,
                    "clientId", clientId,
                    "failedStage", failedStage,
                    "reason", reason,
                    "compensationError", e.getMessage()
            );
            rabbitTemplate.convertAndSend(RabbitMQConfig.ORDER_DLQ, failedCompensation);
            rabbitTemplate.convertAndSend(trackingQueue, Map.of(
                    "orderId", orderId,
                    "clientId", clientId,
                    "stage", "FAILED_ATTEMPT",
                    "details", "Saga compensation failed: " + e.getMessage(),
                    "eventType", "FAILED_ATTEMPT"
            ));
            channel.basicAck(tag, false);
        }
    }
}
