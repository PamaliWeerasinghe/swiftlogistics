package com.example.ros_adapter.config;

import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {

    public static final String ROS_ADAPTER_QUEUE = "ros.adapter.queue";
    public static final String ROS_RETRY_QUEUE = "ros.adapter.retry.queue";
    public static final String DRIVER_DISPATCH_QUEUE = "driver.dispatch.queue";
    public static final String ORDER_TRACKING_QUEUE = "order.tracking.queue";
    public static final String ORDER_DLQ = "order.dlq";
    public static final String ORDER_COMPENSATION_QUEUE = "order.compensation.queue";

    @Bean
    public MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter();
    }

    @Bean
    public Queue rosAdapterQueue() {
        return QueueBuilder.durable(ROS_ADAPTER_QUEUE).build();
    }

    @Bean
    public Queue rosRetryQueue() {
        return QueueBuilder.durable(ROS_RETRY_QUEUE)
                .withArgument("x-message-ttl", 5000)
                .withArgument("x-dead-letter-exchange", "")
                .withArgument("x-dead-letter-routing-key", ROS_ADAPTER_QUEUE)
                .build();
    }

    @Bean
    public Queue driverDispatchQueue() {
        return QueueBuilder.durable(DRIVER_DISPATCH_QUEUE).build();
    }

    @Bean
    public Queue orderTrackingQueue() {
        return QueueBuilder.durable(ORDER_TRACKING_QUEUE)
                .withArgument("x-queue-mode", "lazy")
                .build();
    }

    @Bean
    public Queue orderDlq() {
        return QueueBuilder.durable(ORDER_DLQ).build();
    }

    @Bean
    public Queue orderCompensationQueue() {
        return QueueBuilder.durable(ORDER_COMPENSATION_QUEUE).build();
    }
}