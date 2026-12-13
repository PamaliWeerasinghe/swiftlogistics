package com.example.order_intake;

import com.example.order_intake.config.RabbitMQConfig;
import com.example.order_intake.controller.OrderIntake;
import com.example.order_intake.dto.OrderDTO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(OrderIntake.class)
class OrderIntakeWebTests {
    @Autowired private MockMvc mockMvc;
    @MockitoBean private RabbitTemplate rabbitTemplate;

    @Test
    void validOrderIsAcceptedAndPublishedToIntakeAndTrackingQueues() throws Exception {
        String uniqueOrderId = "SL-WEB-" + java.util.UUID.randomUUID();
        mockMvc.perform(post("/api/v1/orders")
                .contentType("application/json")
                .content("{\"orderId\":\"" + uniqueOrderId + "\",\"clientId\":\"CLI-1\",\"address\":\"Colombo 03\"}"))
                .andExpect(status().isAccepted());

        verify(rabbitTemplate).convertAndSend(eq(RabbitMQConfig.order_intake_queue), org.mockito.ArgumentMatchers.any(OrderDTO.class));
        verify(rabbitTemplate).convertAndSend(eq(RabbitMQConfig.ORDER_TRACKING_QUEUE), org.mockito.ArgumentMatchers.anyMap());
    }

    @Test
    void missingFieldsReturnBadRequest() throws Exception {
        mockMvc.perform(post("/api/v1/orders")
                .contentType("application/json")
                .content("{\"orderId\":\"\",\"clientId\":\"CLI-1\"}"))
                .andExpect(status().isBadRequest());
    }
}
