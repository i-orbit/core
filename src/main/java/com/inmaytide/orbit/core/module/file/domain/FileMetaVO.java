package com.inmaytide.orbit.core.module.file.domain;

import java.time.Instant;

/**
 * Public metadata for a file in the system library.
 *
 * @param id file identifier
 * @param sha256 hexadecimal SHA-256 digest
 * @param originalName name recorded on the first upload
 * @param extension lowercase filename extension without the dot, or null
 * @param verificationStatus result of verifying the content digest
 * @param sizeBytes content length in bytes
 * @param createdAt time of the first upload
 */
public record FileMetaVO(String id, String sha256, String originalName, String extension,
                         FileVerificationStatus verificationStatus, long sizeBytes, Instant createdAt) {

    /**
     * Converts stored metadata without exposing object storage configuration.
     *
     * @param file stored file metadata
     * @return public file metadata
     */
    public static FileMetaVO from(FileMeta file) {
        return new FileMetaVO(file.getId(), file.getSha256(), file.getOriginalName(),
                file.getExtension(), file.getVerificationStatus(), file.getSizeBytes(), file.getCreatedAt());
    }
}
