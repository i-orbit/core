package com.inmaytide.orbit.core.module.system.file.service;

import com.inmaytide.orbit.core.module.file.repository.FileReferenceRepository;
import com.inmaytide.orbit.core.module.file.service.FileReferenceListener;
import com.inmaytide.orbit.core.module.file.domain.FileReferenceEvent;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class FileReferenceListenerTest {

    /** Verifies that redelivery of a cleared slot does not release a later reference. */
    @Test
    void releasesSlotOnlyOnceOnRedelivery() {
        var references = mock(FileReferenceRepository.class);
        var listener = new FileReferenceListener(references, JsonMapper.builder().build());
        var timestamp = Instant.parse("2026-12-14T09:00:00Z");
        String eventId = "715171cd-a00c-4cfd-a812-353122335f70";
        String message = """
                {"id":1,"eventId":"715171cd-a00c-4cfd-a812-353122335f70","tenantId":"tenant",
                 "ownerType":"DEVICE","ownerId":"device","purpose":"PHOTO","referenceKey":"front",
                 "fileId":null,"occurredAt":"2026-12-14T09:00:00Z"}
                """;
        when(references.recordReceipt(eventId)).thenReturn(1, 0);

        listener.consume(message);
        listener.consume(message);

        verify(references, times(2)).recordReceipt(eventId);
        verify(references).releasePrevious(new FileReferenceEvent(UUID.fromString(eventId), "tenant", "DEVICE",
                "device", "PHOTO", "front", null, timestamp));
        verifyNoMoreInteractions(references);
    }

    /** Verifies that a new attachment targets its own slot under a shared purpose. */
    @Test
    void bindsAttachmentToItsOwnSlot() {
        var references = mock(FileReferenceRepository.class);
        var listener = new FileReferenceListener(references, JsonMapper.builder().build());
        String eventId = "715171cd-a00c-4cfd-a812-353122335f70";
        String fileId = "00000000000000000000000000000001";
        var event = new FileReferenceEvent(UUID.fromString(eventId), "tenant", "DEVICE", "device",
                "PHOTO", "rear", fileId, Instant.parse("2026-12-14T09:00:00Z"), "inventory");
        when(references.recordReceipt(eventId)).thenReturn(1);

        listener.consume(JsonMapper.builder().build().writeValueAsString(event));

        verify(references).releasePrevious(event);
        verify(references).bind(event);
        verify(references).cancelReservation(event.fileId(), event.eventId().toString());
    }
}
