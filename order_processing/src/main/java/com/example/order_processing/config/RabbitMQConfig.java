package com.example.order_processing.config;

import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {

    public static final String ORDER_INTAKE_QUEUE = "order.intake.queue";
    public static final String ORDER_INTAKE_RETRY_QUEUE = "order.intake.retry.queue";
    public static final String CMS_ADAPTER_QUEUE = "cms.adapter.queue";
    public static final String ORDER_TRACKING_QUEUE = "order.tracking.queue";
    public static final String ORDER_COMPENSATION_QUEUE = "order.compensation.queue";
    public static final String ORDER_DLQ = "order.dlq";

    @Bean
    public MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter();
    }

    @Bean
    public Queue orderIntakeQueue() {
        return QueueBuilder.durable(ORDER_INTAKE_QUEUE).build();
    }

    @Bean
    public Queue orderIntakeRetryQueue() {
        return QueueBuilder.durable(ORDER_INTAKE_RETRY_QUEUE)
                .withArgument("x-message-ttl", 5000)
                .withArgument("x-dead-letter-exchange", "")
                .withArgument("x-dead-letter-routing-key", ORDER_INTAKE_QUEUE)
                .build();
    }

    @Bean
    public Queue cmsAdapterQueue() {
        return QueueBuilder.durable(CMS_ADAPTER_QUEUE).build();
    }

    @Bean
    public Queue orderTrackingQueue() {
        return QueueBuilder.durable(ORDER_TRACKING_QUEUE)
                .withArgument("x-queue-mode", "lazy")
                .build();
    }

    @Bean
    public Queue orderCompensationQueue() {
        return QueueBuilder.durable(ORDER_COMPENSATION_QUEUE).build();
    }

    @Bean
    public Queue orderDlq() {
        return QueueBuilder.durable(ORDER_DLQ).build();
    }
}