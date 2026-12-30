package com.inmaytide.orbit.core.module.file.domain;

import com.fasterxml.jackson.annotation.JsonAlias;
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
 * @param source originating service, absent on legacy references
 * @param businessType business object type
 * @param businessId business object identifier
 * @param purpose usage within the business object
 * @param referenceKey stable slot identifier within the purpose
 * @param fileId desired file identifier, or null to release the slot
 * @param occurredAt timestamp of the business change
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record FileReferenceEvent(UUID eventId, String tenantId,
                                 @JsonAlias("ownerType") String businessType, @JsonAlias("ownerId") String businessId, String purpose,
                                 String referenceKey, String fileId, Instant occurredAt, String source) {

    /** Restores a legacy reference from its slot, file and timestamp without a service name. */
    public FileReferenceEvent(UUID eventId, String tenantId, String businessType, String businessId, String purpose,
                              String referenceKey, String fileId, Instant occurredAt) {
        this(eventId, tenantId, businessType, businessId, purpose, referenceKey, fileId, occurredAt, null);
    }

    /** Validates the event identifiers, optional file ID, and change timestamp. */
    public FileReferenceEvent {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        if (source != null) validateIdentifier(source, 64, "source");
        validateIdentifier(tenantId, 64, "tenantId");
        validateIdentifier(businessType, 32, "businessType");
        validateIdentifier(businessId, 64, "businessId");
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
