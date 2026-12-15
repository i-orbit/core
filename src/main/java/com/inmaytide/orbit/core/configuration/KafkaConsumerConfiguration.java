package com.inmaytide.orbit.core.configuration;

import com.inmaytide.orbit.core.module.file.service.FileReferenceListener;
import com.inmaytide.orbit.core.module.operationlog.domain.OperationLog;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.listener.ContainerProperties;

@Configuration
public class KafkaConsumerConfiguration {

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, OperationLog> operationLogKafkaListenerContainerFactory(ConsumerFactory<String, OperationLog> consumerFactory) {
        var factory = new ConcurrentKafkaListenerContainerFactory<String, OperationLog>();
        factory.setConsumerFactory(consumerFactory);
        factory.setBatchListener(true);
        factory.setConcurrency(3);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.MANUAL);
        return factory;
    }

    /**
     * Configures record acknowledgments so reference writes finish before offsets are committed.
     *
     * @param consumerFactory configured Kafka consumer factory
     * @return listener factory for file references
     */
    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, String> fileReferenceKafkaListenerContainerFactory(
            ConsumerFactory<String, String> consumerFactory) {
        var factory = new ConcurrentKafkaListenerContainerFactory<String, String>();
        factory.setConsumerFactory(consumerFactory);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);
        factory.setCommonErrorHandler(new DefaultErrorHandler(new FixedBackOff(5000, FixedBackOff.UNLIMITED_ATTEMPTS)));
        return factory;
    }

    /**
     * Declares the topic shared by business producers and the Core consumer.
     *
     * @return file reference topic definition
     */
    @Bean
    public NewTopic fileReferenceTopic() {
        return TopicBuilder.name(FileReferenceListener.TOPIC).build();
    }
}
