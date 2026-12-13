package com.example.order_processing;

import com.example.order_processing.dto.OrderDTO;
import com.example.order_processing.listener.OrderProcessListener;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class OrderProcessingListenerTests {
    private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
    private final Channel channel = mock(Channel.class);

    @Test
    void successfulOrderForwardingAcksAndRoutesToCms() throws Exception {
        OrderProcessListener listener = new OrderProcessListener(rabbit);
        listener.orderListener(new OrderDTO("ORD-1", "CLI-1", "Colombo"), channel, 11L, null);

        verify(rabbit).convertAndSend(eq("cms.adapter.queue"), org.mockito.ArgumentMatchers.any(OrderDTO.class));
        verify(channel).basicAck(11L, false);
    }

    @Test
    void downstreamFailureAtFinalAttemptNacksWithoutSilentlyAcking() throws Exception {
        doThrow(new RuntimeException("CMS unavailable")).when(rabbit).convertAndSend(eq("cms.adapter.queue"), org.mockito.ArgumentMatchers.any(OrderDTO.class));
        OrderProcessListener listener = new OrderProcessListener(rabbit);
        listener.orderListener(new OrderDTO("ORD-2", "CLI-1", "Colombo"), channel, 12L,
                List.of(Map.of("count", 3L)));

        verify(channel).basicNack(12L, false, false);
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
    }

    @Test
    void nullOrderIsNackedCleanly() throws Exception {
        OrderProcessListener listener = new OrderProcessListener(rabbit);
        listener.orderListener(null, channel, 13L, null);
        verify(channel).basicNack(13L, false, false);
    }
}
