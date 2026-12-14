package com.inmaytide.orbit.core.module.file.domain;

import java.util.List;

/**
 * Reports how to split a file and which parts the server has acknowledged.
 *
 * @param uploadId session identifier, or null for an instant match
 * @param partSizeBytes size of each part except the last
 * @param partCount total number of parts for the session
 * @param uploadedParts one-based indices acknowledged by the server
 * @param phase current upload or verification phase
 * @param verifiedBytes bytes read during full-file verification
 * @param failure verification error when the phase is FAILED
 * @param file canonical metadata after an instant match or completion
 */
public record FileUploadStatus(String uploadId, long partSizeBytes, int partCount,
                               List<Integer> uploadedParts, Phase phase, long verifiedBytes,
                               String failure, FileMetaVO file) {

    /** Lifecycle states returned by the upload status endpoint. */
    public enum Phase {
        UPLOADING, VERIFYING, FAILED, COMPLETED
    }
}
