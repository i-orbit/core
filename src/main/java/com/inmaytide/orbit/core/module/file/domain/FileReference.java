package com.inmaytide.orbit.core.module.file.domain;

import java.time.Instant;

/**
 * Records the time interval during which a business field uses a file.
 *
 * @param id reference identifier
 * @param fileId file identifier
 * @param tenantId tenant that owns the reference
 * @param ownerType business object type
 * @param ownerId business object identifier
 * @param purpose field or usage within the business object
 * @param boundAt time when the reference was registered
 * @param releasedAt time when the reference ended, or null while active
 * @param referenceKey stable slot identifier within the purpose
 */
public record FileReference(long id, String fileId, String tenantId, String ownerType, String ownerId,
                            String purpose, Instant boundAt, Instant releasedAt, String referenceKey) {
}
