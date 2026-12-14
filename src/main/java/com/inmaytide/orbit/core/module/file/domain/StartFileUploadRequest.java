package com.inmaytide.orbit.core.module.file.domain;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Describes content before any upload parts are transmitted.
 *
 * @param originalName original attachment name
 * @param sizeBytes total file length in bytes
 * @param sha256 hexadecimal SHA-256 digest of the whole file
 */
public record StartFileUploadRequest(
        @NotBlank @Size(max = 255) String originalName,
        @Min(1) long sizeBytes,
        @NotBlank @Pattern(regexp = "[0-9a-fA-F]{64}") String sha256) {
}
