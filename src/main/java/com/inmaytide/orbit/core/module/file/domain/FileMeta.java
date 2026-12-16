package com.inmaytide.orbit.core.module.file.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import com.inmaytide.orbit.framework.core.domain.AuditableEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.Instant;

/** Metadata for an immutable file stored by its SHA-256 digest. */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("file_meta")
public class FileMeta extends AuditableEntity {

    private String sha256;

    private String originalName;

    private String extension;

    private FileVerificationStatus verificationStatus;

    private long sizeBytes;

    private String bucket;

    private boolean archived;

    private Instant lastAccessedAt;

    private Instant contentPurgedAt;
}
