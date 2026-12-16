package com.inmaytide.orbit.core.module.file.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.inmaytide.orbit.core.module.file.domain.FileMeta;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.Instant;
import java.util.List;

/** Persists file metadata independently of object storage. */
@Mapper
public interface FileMetaRepository extends BaseMapper<FileMeta> {

    /**
     * Locks the file metadata for reference registration.
     *
     * @param id file identifier
     * @return locked metadata, or null when absent
     */
    @Select("SELECT * FROM file_meta WHERE id = #{id} FOR UPDATE")
    FileMeta lockById(String id);

    /** Records a successful stream open for the given active file. */
    @Update("UPDATE file_meta SET last_accessed_at = CURRENT_TIMESTAMP(6) WHERE id = #{id} AND archived = 0")
    void recordAccess(String id);

    /** Restores the given file after the same contents have been uploaded again. */
    @Update("""
            UPDATE file_meta SET archived = 0, content_purged_at = NULL,
                updated_at = CURRENT_TIMESTAMP(6), version = version + 1
            WHERE id = #{id} AND archived = 1
            """)
    void restoreContent(String id);

    /** Returns up to the requested number of stale files without active or pending references. */
    @Select("""
            SELECT f.* FROM file_meta f
            WHERE f.content_purged_at IS NULL
              AND GREATEST(COALESCE(f.last_accessed_at, f.created_at), f.updated_at) < #{cutoff}
              AND NOT EXISTS (SELECT 1 FROM file_reference r WHERE r.file_id = f.id AND r.released_at IS NULL)
              AND NOT EXISTS (SELECT 1 FROM file_reference_reservation p WHERE p.file_id = f.id)
            ORDER BY f.created_at, f.id LIMIT #{limit}
            """)
    List<FileMeta> retentionCandidates(Instant cutoff, int limit);

    /** Rechecks eligibility before making the file unavailable for new downloads or bindings. */
    @Update("""
            UPDATE file_meta f SET archived = 1, version = version + 1
            WHERE f.id = #{id} AND f.content_purged_at IS NULL
              AND GREATEST(COALESCE(f.last_accessed_at, f.created_at), f.updated_at) < #{cutoff}
              AND NOT EXISTS (SELECT 1 FROM file_reference r WHERE r.file_id = f.id AND r.released_at IS NULL)
              AND NOT EXISTS (SELECT 1 FROM file_reference_reservation p WHERE p.file_id = f.id)
            """)
    int claimForCleanup(String id, Instant cutoff);

    /** Records that the stored bytes of the given file have been deleted. */
    @Update("UPDATE file_meta SET content_purged_at = CURRENT_TIMESTAMP(6) WHERE id = #{id} AND archived = 1")
    void markContentPurged(String id);
}
