package com.inmaytide.orbit.core.module.file.service;

import com.inmaytide.orbit.core.module.file.domain.FileReference;
import com.inmaytide.orbit.core.module.file.domain.FileMeta;
import com.inmaytide.orbit.core.module.file.domain.FileUploadStatus;
import com.inmaytide.orbit.core.module.file.domain.StartFileUploadRequest;
import com.inmaytide.orbit.core.module.file.domain.FileMetaVO;
import com.inmaytide.orbit.framework.core.domain.dto.PageResult;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.List;
import java.util.Set;

/** Defines the shared file library operations. */
public interface FileMetaService {

    /**
     * Lists active files from newest to oldest.
     *
     * @param pageNumber one-based page number
     * @param pageSize maximum records on the page
     * @return page of public file metadata
     */
    PageResult<FileMetaVO> list(int pageNumber, int pageSize);

    /**
     * Finds an active file before the client sends any content.
     *
     * @param sha256 hexadecimal content digest
     * @return existing metadata
     */
    FileMetaVO match(String sha256);

    /**
     * Registers uploaded bytes, reusing an existing file with the same server-computed digest.
     *
     * @param upload multipart file content
     * @param expectedHash optional client digest to verify
     * @return metadata for the matched or newly stored file
     */
    FileMetaVO upload(MultipartFile upload, String expectedHash);

    /**
     * Reads the metadata for an active file.
     *
     * @param id file identifier
     * @return stored metadata
     */
    FileMeta get(String id);

    /** Returns metadata for the given IDs, excluding missing and archived files. */
    List<FileMetaVO> listByIds(Set<String> ids);

    /**
     * Opens a stream for the stored content.
     *
     * @param file active file metadata
     * @return content stream that the caller must close
     */
    InputStream open(FileMeta file);

    /** Reserves the given active file until the corresponding reference event reaches Core. */
    void reserveReference(String id, String eventId);

    /** Releases the given reservation after the producer rolls back. */
    void cancelReferenceReservation(String id, String eventId);

    /**
     * Lists references in the current tenant, including those for archived files.
     *
     * @param id file identifier
     * @param history whether to include released references
     * @param pageNumber one-based page number
     * @param pageSize maximum records per page
     * @return page of references
     */
    PageResult<FileReference> references(String id, boolean history, int pageNumber, int pageSize);

    /**
     * Starts a resumable upload or matches existing content.
     *
     * @param request file name, content length and expected digest
     * @return upload session or matched file
     */
    FileUploadStatus startUpload(StartFileUploadRequest request);

    /**
     * Reads acknowledged parts for an upload.
     *
     * @param uploadId upload session identifier
     * @return acknowledged parts or completed file
     */
    FileUploadStatus uploadStatus(String uploadId);

    /**
     * Stores or replaces one part of an upload.
     *
     * @param uploadId upload session identifier
     * @param partNumber one-based part index
     * @param part uploaded part content
     */
    void uploadPart(String uploadId, int partNumber, MultipartFile part);

    /**
     * Schedules verification and assembly of the uploaded parts.
     *
     * @param uploadId upload session identifier
     * @return current upload status
     */
    FileUploadStatus completeUpload(String uploadId);

    /**
     * Cancels an unfinished upload and removes its temporary objects.
     *
     * @param uploadId upload session identifier
     */
    void cancelUpload(String uploadId);
}
