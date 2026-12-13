package com.example.ros_adapter.listener;

import com.example.ros_adapter.config.RabbitMQConfig;
import com.example.ros_adapter.dto.OrderDTO;
import com.rabbitmq.client.Channel;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class RosAdapterListener {

    private static final int MAX_ATTEMPTS = 3;

    @Value("${ros.api.url}")
    private String rosApiUrl;

    @Value("${ros.api.key}")
    private String rosApiKey;

    private final WebClient webClient;
    private final RabbitTemplate rabbitTemplate;

    @Autowired
    public RosAdapterListener(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
        this.webClient = WebClient.builder().build();
    }

    public RosAdapterListener(RabbitTemplate rabbitTemplate, WebClient webClient) {
        this.rabbitTemplate = rabbitTemplate;
        this.webClient = webClient;
    }

    public void handleRouteOptimization(OrderDTO orderDTO, Channel channel, long tag) throws IOException {
        handleRouteOptimization(orderDTO, channel, tag, null);
    }

    public static Map<String, Object> buildVendorRequest(OrderDTO orderDTO) {
        if (orderDTO == null || orderDTO.getOrderId() == null || orderDTO.getOrderId().isBlank()
                || orderDTO.getClientId() == null || orderDTO.getClientId().isBlank()
                || orderDTO.getAddress() == null || orderDTO.getAddress().isBlank()) {
            throw new IllegalArgumentException("orderId, clientId, and address are required");
        }
        return Map.of(
                "orderId", orderDTO.getOrderId(),
                "clientId", orderDTO.getClientId(),
                "deliveryAddress", orderDTO.getAddress(),
                "originDepot", "SwiftLogistics Central Warehouse - Colombo",
                "availableVehicles", List.of("VAN-CMB-01", "VAN-CMB-04", "TRUCK-WP-02"),
                "optimizationGoal", "MINIMIZE_TRANSIT_TIME"
        );
    }

    @RabbitListener(queues = RabbitMQConfig.ROS_ADAPTER_QUEUE)
    public void handleRouteOptimization(OrderDTO orderDTO, Channel channel,
                                        @Header(AmqpHeaders.DELIVERY_TAG) long tag,
                                        @Header(name = "x-death", required = false) List<Map<String, Object>> xDeath) throws IOException {
        System.out.println("\n🗺️ [ROS ADAPTER] Picked up Order: " + orderDTO.getOrderId());

        Map<String, Object> vendorRequest = buildVendorRequest(orderDTO);

        Map<String, Object> driverManifestPayload = new HashMap<>();

        try {
            Map<String, Object> rosResponse = this.webClient.post()
                   .uri(rosApiUrl)
                   .header("X-API-Key", rosApiKey)
                   .contentType(MediaType.APPLICATION_JSON)
                   .bodyValue(vendorRequest)
                   .retrieve()
                   .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {})
                   .block(Duration.ofSeconds(5));

            System.out.println("✔ [ROS ADAPTER] Cloud ROS Confirmed: " + rosResponse);

            driverManifestPayload = new HashMap<>();
            driverManifestPayload.put("orderId", orderDTO.getOrderId());
            driverManifestPayload.put("clientId", orderDTO.getClientId());
            driverManifestPayload.put("address", orderDTO.getAddress());
            driverManifestPayload.put("routeId", rosResponse != null ? rosResponse.get("routeId") : "RT-DEFAULT");
            driverManifestPayload.put("assignedVehicle", rosResponse != null ? rosResponse.get("assignedVehicle") : "VAN-CMB-01");
            driverManifestPayload.put("estimatedDistanceKm", rosResponse != null ? rosResponse.get("estimatedDistanceKm") : 5.0);
            driverManifestPayload.put("estimatedEtaMinutes", rosResponse != null ? rosResponse.get("estimatedEtaMinutes") : 15);

            rabbitTemplate.convertAndSend(RabbitMQConfig.DRIVER_DISPATCH_QUEUE, driverManifestPayload);
            System.out.println("➡️ [ROS ADAPTER] Forwarded Manifest for " + orderDTO.getOrderId() + " to driver.dispatch.queue");

            rabbitTemplate.convertAndSend(RabbitMQConfig.ORDER_TRACKING_QUEUE, Map.of(
                   "orderId", orderDTO.getOrderId(),
                   "clientId", orderDTO.getClientId(),
                   "stage", "ROUTE_OPTIMIZED",
                   "details", "Assigned Vehicle: " + driverManifestPayload.get("assignedVehicle"),
                   "eventType", "ROUTE_OPTIMIZED"
            ));

            channel.basicAck(tag, false);

        } catch (Exception e) {
            String orderId = orderDTO.getOrderId();
            int attempt = getAttempt(xDeath);
            String reason = "ROS optimization call failed: " + e.getMessage();

            if (attempt < MAX_ATTEMPTS) {
                System.out.println("⚠️ [ROS ADAPTER] Retry " + (attempt + 1) + " for order " + orderId + " after temporary failure.");
                rabbitTemplate.convertAndSend(RabbitMQConfig.ROS_RETRY_QUEUE, orderDTO);
                channel.basicNack(tag, false, false);
                return;
            }

            publishCompensation(orderDTO, "ROS", reason);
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
                "details", "ROS failure: " + reason,
                "eventType", "FAILED_ATTEMPT"
        ));
    }
}