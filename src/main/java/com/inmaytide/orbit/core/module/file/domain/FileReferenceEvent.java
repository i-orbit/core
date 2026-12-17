package com.inmaytide.orbit.core.module.file.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.inmaytide.orbit.framework.core.utils.FileIds;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Sets or clears one business file reference slot.
 *
 * @param eventId globally unique event identifier, stable across retries
 * @param tenantId tenant that owns the reference
 * @param ownerType business object type
 * @param ownerId business object identifier
 * @param purpose usage within the business object
 * @param referenceKey stable slot identifier within the purpose
 * @param fileId desired file identifier, or null to release the slot
 * @param occurredAt timestamp of the business change
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record FileReferenceEvent(UUID eventId, String tenantId, String ownerType, String ownerId, String purpose,
                                 String referenceKey, String fileId, Instant occurredAt) {

    /** Validates the event identifiers, optional file ID, and change timestamp. */
    public FileReferenceEvent {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        validateIdentifier(tenantId, 64, "tenantId");
        validateIdentifier(ownerType, 32, "ownerType");
        validateIdentifier(ownerId, 64, "ownerId");
        validateIdentifier(purpose, 64, "purpose");
        validateIdentifier(referenceKey, 64, "referenceKey");
        if (fileId != null && !FileIds.hasLibraryFormat(fileId)) {
            throw new IllegalArgumentException("Invalid fileId");
        }
    }

    /**
     * Requires a nonempty identifier without the Kafka key separator.
     *
     * @param value identifier to validate
     * @param maximumLength storage limit
     * @param field field name for validation failures
     */
    private static void validateIdentifier(String value, int maximumLength, String field) {
        if (value == null || value.length() > maximumLength || !value.matches("[a-zA-Z0-9_.-]+")) {
            throw new IllegalArgumentException("Invalid " + field);
        }
    }
}
