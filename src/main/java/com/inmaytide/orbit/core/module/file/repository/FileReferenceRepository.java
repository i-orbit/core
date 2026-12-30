package com.inmaytide.orbit.core.module.file.repository;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.inmaytide.orbit.core.module.file.domain.FileReference;
import com.inmaytide.orbit.core.module.file.domain.FileReferenceEvent;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;


/** Stores all business file references in Core. */
@Mapper
public interface FileReferenceRepository {

    /**
     * Registers an event once in the reference update transaction.
     *
     * @param eventId producer idempotency key
     * @return one for a new receipt, zero for a duplicate
     */
    @Insert("INSERT IGNORE INTO file_reference_receipt (event_id) VALUES (#{eventId})")
    int recordReceipt(String eventId);

    /**
     * Releases the previous file assigned to the reference slot when its value changes.
     *
     * @param event desired state of a reference slot
     */
    @Update("""
            UPDATE file_reference SET released_at = GREATEST(bound_at, #{occurredAt})
            WHERE tenant_id = #{tenantId} AND owner_type = #{businessType} AND owner_id = #{businessId}
              AND purpose = #{purpose} AND reference_key = #{referenceKey} AND released_at IS NULL
              AND NOT (file_id <=> #{fileId,jdbcType=VARCHAR})
            """)
    void releasePrevious(FileReferenceEvent event);

    /**
     * Registers the desired file when it exists and the slot has no active reference.
     *
     * @param event desired state of a reference slot
     */
    @Insert("""
            INSERT INTO file_reference (file_id, tenant_id, owner_type, owner_id, purpose, bound_at, reference_key, source)
            SELECT f.id, #{tenantId}, #{businessType}, #{businessId}, #{purpose}, #{occurredAt}, #{referenceKey}, #{source}
            FROM file_meta f
            LEFT JOIN file_reference r ON r.tenant_id = #{tenantId} AND r.owner_type = #{businessType}
              AND r.owner_id = #{businessId} AND r.purpose = #{purpose} AND r.reference_key = #{referenceKey}
              AND r.released_at IS NULL
            WHERE f.id = #{fileId} AND f.archived = 0 AND r.id IS NULL
            """)
    void bind(FileReferenceEvent event);

    /** Protects a file while the producer commits and publishes its reference event. */
    @Insert("INSERT INTO file_reference_reservation (event_id, file_id) VALUES (#{eventId}, #{id})")
    void reserve(String id, String eventId);

    /** Releases a reservation after the matching event is applied or the producer rolls back. */
    @Delete("DELETE FROM file_reference_reservation WHERE event_id = #{eventId} AND file_id = #{id}")
    void cancelReservation(String id, String eventId);

    /**
     * Finds references belonging to the caller's tenant.
     *
     * @param page requested page
     * @param id file identifier
     * @param tenant tenant identifier
     * @param history whether to include released references
     * @return the requested page
     */
    @Select("""
            SELECT id, file_id, tenant_id, owner_type AS business_type, owner_id AS business_id,
                   purpose, bound_at, released_at, reference_key, source
            FROM file_reference
            WHERE file_id = #{id} AND tenant_id = #{tenant}
              AND (#{history} OR released_at IS NULL)
            ORDER BY id DESC
            """)
    Page<FileReference> selectReferences(Page<FileReference> page, @Param("id") String id,
                                        @Param("tenant") String tenant, @Param("history") boolean history);
}
