package com.inmaytide.orbit.core.module.task;

import com.inmaytide.orbit.framework.core.domain.dto.TaskEvent;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
public class TaskKafkaConfiguration {
    private static final String DLT = TaskEvent.TOPIC + ".DLT";

    /** Returns the ordered task command topic. */
    @Bean
    NewTopic taskTopic() {
        return TopicBuilder.name(TaskEvent.TOPIC).build();
    }

    /** Returns the recovery topic for failed commands. */
    @Bean
    NewTopic taskDeadLetterTopic() {
        return TopicBuilder.name(DLT).build();
    }

    /** Uses the configured consumer and producer to acknowledge only persisted or quarantined records. */
    @Bean
    ConcurrentKafkaListenerContainerFactory<String, String> taskKafkaFactory(
            ConsumerFactory<String, String> consumers, KafkaTemplate<String, Object> producer) {
        var recoverer = new DeadLetterPublishingRecoverer(producer, (record, error) -> new TopicPartition(DLT, -1));
        recoverer.setFailIfSendResultIsError(true);
        var factory = new ConcurrentKafkaListenerContainerFactory<String, String>();
        factory.setConsumerFactory(consumers);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);
        factory.setCommonErrorHandler(new DefaultErrorHandler(recoverer, new FixedBackOff(2000, 3)));
        return factory;
    }
}
