package com.example.notification_tracking;

import com.example.notification_tracking.controller.TrackingController;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TrackingController.class)
class TrackingControllerWebTests {
    @Autowired private MockMvc mockMvc;
    @Autowired private TrackingController controller;
    @MockitoBean private RabbitTemplate rabbitTemplate;

    @Test
    void trackedOrderReturnsExpectedLifecycleStage() throws Exception {
        Channel channel = org.mockito.Mockito.mock(Channel.class);
        controller.consumeTrackingEvent(Map.of(
                "orderId", "ORD-TRACK-1", "clientId", "CLI-1", "stage", "CMS_VERIFIED",
                "details", "Legacy CMS verified the order", "eventType", "CMS_VERIFIED"), channel, 100L);

        mockMvc.perform(get("/api/tracking/orders/ORD-TRACK-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value("ORD-TRACK-1"))
                .andExpect(jsonPath("$.currentStage").value("CMS_VERIFIED"));
    }

    @Test
    void unknownOrderReturnsNotFound() throws Exception {
        mockMvc.perform(get("/api/tracking/orders/UNKNOWN-ORDER"))
                .andExpect(status().isNotFound());
    }
}
