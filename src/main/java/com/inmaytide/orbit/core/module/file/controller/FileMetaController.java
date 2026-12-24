package com.inmaytide.orbit.core.module.file.controller;

import com.inmaytide.orbit.core.module.file.domain.FileReference;
import com.inmaytide.orbit.core.module.file.domain.FileUploadStatus;
import com.inmaytide.orbit.core.module.file.domain.StartFileUploadRequest;
import com.inmaytide.orbit.core.module.file.domain.FileMetaVO;
import com.inmaytide.orbit.core.module.file.service.FileMetaService;
import com.inmaytide.orbit.framework.core.domain.dto.PageResult;
import com.inmaytide.orbit.framework.core.utils.MoreStrings;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Provides the common entry point for system file uploads and downloads. */
@RestController
@RequiredArgsConstructor
@Tag(name = "System file library")
@RequestMapping("/api/files")
@ConditionalOnProperty(name = "application.file-library.enabled", havingValue = "true")
public class FileMetaController {

    private static final String SHA256_PATTERN = "[0-9a-fA-F]{64}";

    private static final String UPLOAD_ID_PATTERN =
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    private final FileMetaService service;

    /**
     * Lists active file metadata.
     *
     * @param pageNumber one-based page number
     * @param pageSize maximum records per page
     * @return requested page
     */
    @GetMapping(params = "!ids")
    public PageResult<FileMetaVO> list(@RequestParam(defaultValue = "1") @Min(1) int pageNumber,
                                       @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        return service.list(pageNumber, pageSize);
    }

    /**
     * Resolves an existing file without receiving a multipart body.
     *
     * @param sha256 hexadecimal content digest
     * @return matched metadata, or HTTP 404 on a miss
     */
    @GetMapping("/match")
    public FileMetaVO match(@RequestParam @Pattern(regexp = SHA256_PATTERN) String sha256) {
        return service.match(sha256);
    }

    /**
     * Uploads a file or resolves its existing metadata.
     *
     * @param file multipart file content
     * @param sha256 optional digest to verify against the uploaded bytes
     * @return canonical metadata for the content
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public FileMetaVO upload(@RequestPart("file") MultipartFile file,
                             @RequestParam(required = false) @Pattern(regexp = SHA256_PATTERN) String sha256) {
        return service.upload(file, sha256);
    }

    /**
     * Starts a split upload or returns an existing file.
     *
     * @param request file name, total size and expected SHA-256
     * @return matched file or the session and its part layout
     */
    @PostMapping("/uploads")
    public FileUploadStatus startUpload(@Valid @RequestBody StartFileUploadRequest request) {
        return service.startUpload(request);
    }

    /**
     * Lists acknowledged parts so the client can resume an interrupted upload.
     *
     * @param uploadId upload session identifier
     * @return upload progress or completed file
     */
    @GetMapping("/uploads/{uploadId}")
    public FileUploadStatus uploadStatus(@PathVariable @Pattern(regexp = UPLOAD_ID_PATTERN) String uploadId) {
        return service.uploadStatus(uploadId);
    }

    /**
     * Uploads or replaces an individual part.
     *
     * @param uploadId upload session identifier
     * @param partNumber one-based part index
     * @param part multipart body containing just this part
     */
    @PutMapping(value = "/uploads/{uploadId}/parts/{partNumber}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void uploadPart(@PathVariable @Pattern(regexp = UPLOAD_ID_PATTERN) String uploadId,
                           @PathVariable @Min(1) int partNumber, @RequestPart("file") MultipartFile part) {
        service.uploadPart(uploadId, partNumber, part);
    }

    /**
     * Schedules verification and assembly after all parts arrive.
     *
     * @param uploadId upload session identifier
     * @return current status for polling
     */
    @PostMapping("/uploads/{uploadId}/complete")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public FileUploadStatus completeUpload(@PathVariable @Pattern(regexp = UPLOAD_ID_PATTERN) String uploadId) {
        return service.completeUpload(uploadId);
    }

    /**
     * Cancels a session and removes its temporary parts.
     *
     * @param uploadId upload session identifier
     */
    @DeleteMapping("/uploads/{uploadId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelUpload(@PathVariable @Pattern(regexp = UPLOAD_ID_PATTERN) String uploadId) {
        service.cancelUpload(uploadId);
    }

    /**
     * Returns metadata for an active file.
     *
     * @param id file identifier
     * @return file metadata
     */
    @GetMapping("/{id}")
    public FileMetaVO get(@PathVariable String id) {
        return FileMetaVO.from(service.get(id));
    }

    /** Returns public metadata for the requested active file IDs. */
    @GetMapping(params = "ids")
    public List<FileMetaVO> listByIds(@RequestParam("ids") @Size(max = 200) String ids) {
        return service.listByIds(new HashSet<>(MoreStrings.splitByCommas(ids)));
    }

    /**
     * Lists current or historical business references visible in the caller's tenant.
     *
     * @param id file identifier
     * @param history whether to include released references
     * @param pageNumber one-based page number
     * @param pageSize maximum records per page
     * @return page of references
     */
    @PreAuthorize("hasRole('TENANT_ADMIN')")
    @GetMapping("/{id}/references")
    public PageResult<FileReference> references(@PathVariable String id,
            @RequestParam(defaultValue = "false") boolean history,
            @RequestParam(defaultValue = "1") @Min(1) int pageNumber,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize) {
        return service.references(id, history, pageNumber, pageSize);
    }

    /**
     * Streams a file as an attachment using its original filename.
     *
     * @param id file identifier
     * @param response HTTP response receiving the bytes
     * @throws IOException if reading or writing the content fails
     */
    @GetMapping("/{id}/content")
    public void download(@PathVariable String id, HttpServletResponse response) throws IOException {
        var file = service.get(id);
        try (var input = service.open(file)) {
            response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
            response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
            response.setContentLengthLong(file.getSizeBytes());
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                    .filename(file.getOriginalName(), StandardCharsets.UTF_8).build().toString());
            input.transferTo(response.getOutputStream());
        }
    }

    /** Reserves the file for the given pending business reference event. */
    @PostMapping("/{id}/reference-reservations/{eventId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reserveReference(@PathVariable String id,
                                 @PathVariable @Pattern(regexp = UPLOAD_ID_PATTERN) String eventId) {
        service.reserveReference(id, eventId);
    }

    /** Releases the reservation for the given rolled-back reference event. */
    @DeleteMapping("/{id}/reference-reservations/{eventId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelReference(@PathVariable String id,
                                @PathVariable @Pattern(regexp = UPLOAD_ID_PATTERN) String eventId) {
        service.cancelReferenceReservation(id, eventId);
    }
}
