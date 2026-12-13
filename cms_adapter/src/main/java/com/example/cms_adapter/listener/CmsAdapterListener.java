package com.example.cms_adapter.listener;

import com.example.cms_adapter.config.RabbitMQConfig;
import com.example.cms_adapter.dto.OrderDTO;
import com.rabbitmq.client.Channel;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Component
public class CmsAdapterListener {
    private static final String cms_adapter_queue = "cms.adapter.queue";
    private static final String wms_adapter_queue = "wms.adapter.queue";
    private static final int MAX_ATTEMPTS = 3;

    private final RabbitTemplate rabbitTemplate;
    private final WebClient webClient;

    @org.springframework.beans.factory.annotation.Value("${cms.soap.url:http://localhost:8080/mock-cms/services/OrderService}")
    private String cmsSoapUrl;

    @Autowired
    public CmsAdapterListener(RabbitTemplate rabbitTemplate){
        this(rabbitTemplate, WebClient.builder().build());
    }

    public CmsAdapterListener(RabbitTemplate rabbitTemplate, WebClient webClient){
        this.rabbitTemplate = rabbitTemplate;
        this.webClient = webClient;
    }

    public void getOrdersFromCmsQueue(OrderDTO orderDTO, Channel channel, long tag) throws IOException {
        getOrdersFromCmsQueue(orderDTO, channel, tag, null);
    }

    @RabbitListener(queues = cms_adapter_queue)
    public void getOrdersFromCmsQueue(OrderDTO orderDTO, Channel channel,
                                      @Header(AmqpHeaders.DELIVERY_TAG) long tag,
                                      @Header(name = "x-death", required = false) List<Map<String, Object>> xDeath) throws IOException {
        System.out.println("\n [CMS Adapter] Picked up Order "+orderDTO.getOrderId());

        try {
            System.out.println("\n [CMS Adapter] Translating JSON to SOAP/XML format...");
            String soapXmlPayload = convertToSoapXml(orderDTO);

            System.out.println("\n [CMS Adapter] Sending SOAP/XML to CMS...");

            String cmsResponse = this.webClient.post()
                    .uri(cmsSoapUrl)
                    .contentType(MediaType.TEXT_XML)
                    .bodyValue(soapXmlPayload)
                    .retrieve()
                    .bodyToMono(String.class)
                    .block(Duration.ofSeconds(5));

            System.out.println("[CMS Adapter] Response to the Legacy CMS" + cmsResponse);

            rabbitTemplate.convertAndSend(RabbitMQConfig.ORDER_TRACKING_QUEUE, Map.of(
                    "orderId", orderDTO.getOrderId(),
                    "clientId", orderDTO.getClientId(),
                    "stage", "CMS_VERIFIED",
                    "details", "Legacy CMS verified the order",
                    "eventType", "CMS_VERIFIED"
            ));
            rabbitTemplate.convertAndSend(wms_adapter_queue, orderDTO);
            channel.basicAck(tag, false);

        } catch (Exception e) {
            String orderId = orderDTO.getOrderId();
            int attempt = getAttempt(xDeath);
            String reason = "CMS SOAP call failed: " + e.getMessage();

            if (attempt < MAX_ATTEMPTS) {
                System.out.println("⚠️ [CMS Adapter] Retry " + (attempt + 1) + " for order " + orderId + " after temporary failure.");
                rabbitTemplate.convertAndSend(RabbitMQConfig.CMS_RETRY_QUEUE, orderDTO);
                channel.basicNack(tag, false, false);
                return;
            }

            publishCompensation(orderDTO, "CMS", reason);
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
                "details", "CMS failure: " + reason,
                "eventType", "FAILED_ATTEMPT"
        ));
    }

    public static String convertToSoapXml(OrderDTO orderDTO){
        return "<soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\" xmlns:ord=\"http://example.com/order\">\n" +
                "   <soapenv:Header/>\n" +
                "   <soapenv:Body>\n" +
                "      <ord:Order>\n" +
                "         <ord:OrderId>" + escapeXml(orderDTO.getOrderId()) + "</ord:OrderId>\n" +
                "         <ord:ClientId>" + escapeXml(orderDTO.getClientId()) + "</ord:ClientId>\n" +
                "         <ord:Address>" + escapeXml(orderDTO.getAddress()) + "</ord:Address>\n" +
                "      </ord:Order>\n" +
                "   </soapenv:Body>\n" +
                "</soapenv:Envelope>";
    }

    static String escapeXml(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}
