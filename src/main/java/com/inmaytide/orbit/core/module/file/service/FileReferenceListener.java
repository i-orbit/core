package com.inmaytide.orbit.core.module.file.service;

import com.inmaytide.orbit.core.module.file.repository.FileReferenceRepository;
import com.inmaytide.orbit.core.module.file.domain.FileReferenceEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;


@Component
@RequiredArgsConstructor
public class FileReferenceListener {

    public static final String TOPIC = "orbit.file-reference.changes";

    private final FileReferenceRepository references;
    private final ObjectMapper objectMapper;

    /**
     * Applies one file reference event and its receipt atomically before Kafka commits the offset.
     *
     * @param message serialized desired reference state
     */
    @KafkaListener(topics = TOPIC, groupId = "core-file-references",
            containerFactory = "fileReferenceKafkaListenerContainerFactory")
    @Transactional
    public void consume(String message) {
        FileReferenceEvent event = objectMapper.readValue(message, FileReferenceEvent.class);
        if (references.recordReceipt(event.eventId().toString()) == 0) {
            return;
        }
        references.releasePrevious(event);
        if (event.fileId() != null) {
            references.bind(event);
            references.cancelReservation(event.fileId(), event.eventId().toString());
        }
    }
}
