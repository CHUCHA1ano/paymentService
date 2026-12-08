package com.innowise.paymentservice.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Declares the payment topic. KafkaAdmin creates it on startup when the broker
 * allows auto-creation; the paymentService owns the topic, orderService only
 * consumes it.
 * <p>
 * Retention is bounded so the topic does not grow forever. Replication is
 * configurable: 1 for the single-node dev compose, 3 in a production cluster.
 */
@Configuration
public class KafkaTopicConfig {

    @Bean
    public NewTopic createPaymentTopic(
            @Value("${app.kafka.topics.create-payment}") String topic,
            @Value("${app.kafka.topics.create-payment-partitions:1}") int partitions,
            @Value("${app.kafka.topics.create-payment-replicas:1}") int replicas,
            @Value("${app.kafka.topics.create-payment-retention-ms:604800000}") long retentionMs) {
        return TopicBuilder.name(topic)
                .partitions(partitions)
                .replicas(replicas)
                .config(TopicConfig.RETENTION_MS_CONFIG, Long.toString(retentionMs))
                .config(TopicConfig.CLEANUP_POLICY_CONFIG, TopicConfig.CLEANUP_POLICY_DELETE)
                .build();
    }
}
