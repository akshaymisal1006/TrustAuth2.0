package com.trustauth.platform.common.metrics;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.ListConsumerGroupOffsetsResult;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Component
@Slf4j
public class KafkaLagReporter {

    private final KafkaAdmin kafkaAdmin;
    private final MeterRegistry meterRegistry;

    // topic:partition -> lag value (atomic for thread-safety with Gauge)
    private final ConcurrentHashMap<String, AtomicLong> lagGauges = new ConcurrentHashMap<>();

    private static final String[] CONSUMER_GROUPS = {
        "audit-service-group",
        "security-alert-group"
    };

    public KafkaLagReporter(KafkaAdmin kafkaAdmin, MeterRegistry meterRegistry) {
        this.kafkaAdmin = kafkaAdmin;
        this.meterRegistry = meterRegistry;
    }

    @Scheduled(fixedDelay = 30_000)
    public void reportConsumerLag() {
        try (AdminClient adminClient = AdminClient.create(kafkaAdmin.getConfigurationProperties())) {
            for (String groupId : CONSUMER_GROUPS) {
                ListConsumerGroupOffsetsResult result =
                    adminClient.listConsumerGroupOffsets(groupId);

                Map<TopicPartition, OffsetAndMetadata> offsets =
                    result.partitionsToOffsetAndMetadata().get();

                Map<TopicPartition, Long> endOffsets =
                    adminClient.listOffsets(endOffsetsFor(offsets.keySet())).all().get()
                        .entrySet().stream()
                        .collect(java.util.stream.Collectors.toMap(
                            Map.Entry::getKey,
                            e -> e.getValue().offset()
                        ));

                offsets.forEach((tp, om) -> {
                    long endOffset = endOffsets.getOrDefault(tp, om.offset());
                    long lag = Math.max(0, endOffset - om.offset());

                    String key = groupId + ":" + tp.topic() + ":" + tp.partition();
                    lagGauges.computeIfAbsent(key, k -> {
                        AtomicLong gauge = new AtomicLong(lag);
                        Gauge.builder("kafka.consumer.lag", gauge, AtomicLong::get)
                            .tag("group", groupId)
                            .tag("topic", tp.topic())
                            .tag("partition", String.valueOf(tp.partition()))
                            .description("Kafka consumer lag (messages behind)")
                            .register(meterRegistry);
                        return gauge;
                    }).set(lag);
                });
            }
        } catch (Exception e) {
            log.warn("Failed to report Kafka consumer lag: {}", e.getMessage());
        }
    }

    private Map<TopicPartition, org.apache.kafka.clients.admin.OffsetSpec> endOffsetsFor(
            java.util.Set<TopicPartition> partitions) {
        return partitions.stream().collect(java.util.stream.Collectors.toMap(
            tp -> tp,
            tp -> org.apache.kafka.clients.admin.OffsetSpec.latest()
        ));
    }
}
