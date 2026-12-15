package com.inmaytide.orbit.core.module.file.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.PageDTO;
import com.inmaytide.orbit.core.module.file.client.FileReferenceUsage;
import com.inmaytide.orbit.core.module.file.domain.*;
import com.inmaytide.orbit.core.module.file.repository.FileMetaRepository;
import com.inmaytide.orbit.core.module.file.repository.FileReferenceRepository;
import com.inmaytide.orbit.core.module.file.service.FileMetaService;
import com.inmaytide.orbit.framework.core.domain.dto.PageResult;
import com.inmaytide.orbit.framework.security.SecurityUtils;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RMap;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.HttpStatus;
import org.springframework.security.task.DelegatingSecurityContextTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClientException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.AbortMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompletedMultipartUpload;
import software.amazon.awssdk.services.s3.model.CompletedPart;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.Delete;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.UploadPartCopyRequest;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.io.OutputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.LongConsumer;
import java.util.function.Supplier;

/** Manages shared system files and deduplicates their immutable content. */
@Service
@Slf4j
@ConditionalOnProperty(name = "application.file-library.enabled", havingValue = "true")
public class FileMetaServiceImpl implements FileMetaService {

    private static final String FILE_LOCK_PREFIX = "orbit:core:system-file:";
    private static final String SESSION_PREFIX = "orbit:core:system-file-upload:";
    private static final String PART_PREFIX = "system-file-uploads/";
    private static final String PART_FIELD_PREFIX = "part:";
    private static final Duration SESSION_TTL = Duration.ofHours(24);
    private static final Duration VERIFICATION_START_TIMEOUT = Duration.ofMinutes(2);
    private static final String VERIFICATION_REQUEST = "verificationRequestedAt";
    private static final String VERIFIED_BYTES = "verifiedBytes";
    private static final String FAILURE = "failure";
    private static final long PART_SIZE = 16L * 1024 * 1024;
    private static final int MAX_PARTS = 10_000;

    private final FileMetaRepository repository;
    private final FileReferenceRepository references;
    private final List<FileReferenceUsage> referenceUsageSources;
    private final S3Client storage;
    private final RedissonClient redisson;
    private final String bucket;
    private final Executor verificationExecutor;

    /**
     * Creates the service for the configured object storage bucket.
     *
     * @param repository metadata repository
     * @param references Core reference repository
     * @param referenceUsageSources live usage checks for producers with pending events
     * @param storage SeaweedFS S3 client
     * @param redisson distributed lock client
     * @param bucket bucket for new files
     * @param verificationExecutor executor for full-file verification
     */
    public FileMetaServiceImpl(FileMetaRepository repository, FileReferenceRepository references,
                               List<FileReferenceUsage> referenceUsageSources,
                               S3Client storage, RedissonClient redisson,
                               @Value("${application.file-library.bucket}") String bucket,
                               @Qualifier("fileMetaVerificationExecutor") TaskExecutor verificationExecutor) {
        this.repository = repository;
        this.references = references;
        this.referenceUsageSources = referenceUsageSources;
        this.storage = storage;
        this.redisson = redisson;
        this.bucket = bucket;
        this.verificationExecutor = new DelegatingSecurityContextTaskExecutor(verificationExecutor);
    }

    @Override
    public PageResult<FileMetaVO> list(int pageNumber, int pageSize) {
        var page = repository.selectPage(new PageDTO<>(pageNumber, pageSize),
                Wrappers.<FileMeta>lambdaQuery().eq(FileMeta::isArchived, false)
                        .orderByDesc(FileMeta::getCreatedAt, FileMeta::getId));
        return PageResult.<FileMetaVO>withPageRequest(pageNumber, pageSize)
                .total(page.getTotal())
                .elements(page.getRecords().stream().map(FileMetaVO::from).toList())
                .build();
    }

    @Override
    public FileMetaVO match(String sha256) {
        FileMeta file = findByHash(sha256.toLowerCase(Locale.ROOT));
        if (file == null || file.isArchived()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "System file not found");
        }
        return FileMetaVO.from(file);
    }

    @Override
    public FileMetaVO upload(MultipartFile upload, String expectedHash) {
        String sha256 = hash(upload);
        if (expectedHash != null && !sha256.equalsIgnoreCase(expectedHash)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "SHA-256 does not match the uploaded file");
        }

        return register(sha256, upload.getSize(), () -> fileName(upload.getOriginalFilename()),
                (targetBucket, key) -> putPart(upload, targetBucket, key));
    }

    @Override
    public FileUploadStatus startUpload(StartFileUploadRequest request) {
        long size = request.sizeBytes();
        if (size > PART_SIZE * MAX_PARTS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File size is outside the supported range");
        }
        String sha256 = request.sha256().toLowerCase(Locale.ROOT);
        FileMeta matched = findByHash(sha256);
        if (matched != null && !matched.isArchived()) {
            checkSize(matched, size);
            return new FileUploadStatus(null, 0, 0, List.of(), FileUploadStatus.Phase.COMPLETED,
                    size, null, FileMetaVO.from(matched));
        }

        String uploadId = UUID.randomUUID().toString();
        RMap<String, String> session = session(uploadId);
        session.putAll(Map.of("name", fileName(request.originalName()), "size", Long.toString(size),
                "sha256", sha256, "bucket", bucket));
        session.expire(SESSION_TTL);
        return new FileUploadStatus(uploadId, PART_SIZE, partCount(size), List.of(),
                FileUploadStatus.Phase.UPLOADING, 0, null, null);
    }

    @Override
    public FileUploadStatus uploadStatus(String uploadId) {
        var state = readSession(session(uploadId));
        return status(uploadId, state);
    }

    /**
     * Converts the current session snapshot to a response.
     *
     * @param uploadId upload session identifier
     * @param state current session fields
     * @return upload status
     */
    private FileUploadStatus status(String uploadId, Map<String, String> state) {
        long size = Long.parseLong(state.get("size"));
        String fileId = state.get("fileId");
        String failure = state.get(FAILURE);
        FileUploadStatus.Phase phase = FileUploadStatus.Phase.UPLOADING;
        FileMetaVO file = null;
        long verifiedBytes = Long.parseLong(state.getOrDefault(VERIFIED_BYTES, "0"));
        if (fileId != null) {
            phase = FileUploadStatus.Phase.COMPLETED;
            file = FileMetaVO.from(get(fileId));
            verifiedBytes = size;
        } else if (state.containsKey(VERIFICATION_REQUEST)) {
            phase = FileUploadStatus.Phase.VERIFYING;
            failure = null;
        } else if (failure != null) {
            phase = FileUploadStatus.Phase.FAILED;
        }
        return new FileUploadStatus(uploadId, PART_SIZE, partCount(size), uploadedParts(state),
                phase, verifiedBytes, failure, file);
    }

    @Override
    public void uploadPart(String uploadId, int partNumber, MultipartFile part) {
        withLock(SESSION_PREFIX + "lock:" + uploadId, () -> {
            RMap<String, String> session = session(uploadId);
            var state = session.getAll(Set.of("fileId", "size", "bucket", VERIFICATION_REQUEST));
            if (!state.containsKey("size")) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Upload session is missing or expired");
            }
            if (state.containsKey("fileId")) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Upload is already complete");
            }
            if (state.containsKey(VERIFICATION_REQUEST)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Upload verification is in progress");
            }
            long size = Long.parseLong(state.get("size"));
            if (partNumber < 1 || partNumber > partCount(size)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Part number is outside the upload range");
            }
            long expectedSize = Math.min(PART_SIZE, size - PART_SIZE * (partNumber - 1));
            if (part.getSize() != expectedSize) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Part length does not match the upload");
            }
            session.expire(SESSION_TTL);
            putPart(part, state.get("bucket"), partKey(uploadId, partNumber));
            session.fastPut(PART_FIELD_PREFIX + partNumber, "1");
            session.fastRemove(FAILURE, VERIFIED_BYTES);
            return null;
        });
    }

    @Override
    public FileUploadStatus completeUpload(String uploadId) {
        RMap<String, String> session = session(uploadId);
        String request = Long.toString(System.currentTimeMillis());
        RLock lock = redisson.getLock(SESSION_PREFIX + "lock:" + uploadId);
        if (!lock.tryLock()) {
            FileUploadStatus current = uploadStatus(uploadId);
            if (current.phase() == FileUploadStatus.Phase.VERIFYING
                    || current.phase() == FileUploadStatus.Phase.COMPLETED) {
                return current;
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An upload operation is still in progress");
        }

        boolean claimed;
        try {
            var state = readSession(session);
            if (state.containsKey("fileId")) {
                return status(uploadId, state);
            }
            long size = Long.parseLong(state.get("size"));
            if (uploadedParts(state).size() != partCount(size)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Upload is missing parts");
            }
            String previousRequest = state.get(VERIFICATION_REQUEST);
            // A crashed worker releases its lock so a stale verification request can be retried.
            claimed = previousRequest == null
                    || Long.parseLong(request) - Long.parseLong(previousRequest) >= VERIFICATION_START_TIMEOUT.toMillis();
            if (claimed) {
                session.expire(SESSION_TTL);
                session.fastPut(VERIFICATION_REQUEST, request);
            }
        } finally {
            lock.unlock();
        }
        if (claimed) {
            try {
                verificationExecutor.execute(() -> verifyUpload(uploadId, request));
            } catch (RejectedExecutionException e) {
                session.remove(VERIFICATION_REQUEST, request);
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "File verification is busy; retry", e);
            }
        }
        return uploadStatus(uploadId);
    }

    /**
     * Verifies one claimed upload in the background and records the outcome for polling.
     *
     * @param uploadId upload session identifier
     * @param request current verification claim
     */
    private void verifyUpload(String uploadId, String request) {
        RMap<String, String> session = session(uploadId);
        withLock(SESSION_PREFIX + "lock:" + uploadId, () -> {
            var state = session.readAllMap();
            if (!request.equals(state.get(VERIFICATION_REQUEST))) {
                return null;
            }
            try {
                session.expire(SESSION_TTL);
                session.fastRemove(FAILURE, VERIFIED_BYTES);
                finishUpload(uploadId, session, state);
            } catch (ResponseStatusException e) {
                session.fastPut(FAILURE, e.getReason());
            } catch (RuntimeException e) {
                log.warn("System file verification failed for upload {}", uploadId, e);
                session.fastPut(FAILURE, "File verification failed; retry");
            } finally {
                session.remove(VERIFICATION_REQUEST, request);
            }
            return null;
        });
    }

    /**
     * Reads the supplied bytes and publishes the canonical object only after verification.
     *
     * @param uploadId upload session identifier
     * @param session Redis state used to report progress
     * @param state session snapshot taken under the upload lock
     */
    private void finishUpload(String uploadId, RMap<String, String> session, Map<String, String> state) {
        long size = Long.parseLong(state.get("size"));
        String sha256 = state.get("sha256");
        String sourceBucket = state.get("bucket");
        List<Integer> parts = uploadedParts(state);
        List<VerifiedPart> sources = verifyParts(uploadId, sourceBucket, parts, size, sha256,
                bytes -> session.fastPut(VERIFIED_BYTES, Long.toString(bytes)));
        FileMetaVO file = register(sha256, size, () -> state.get("name"),
                (targetBucket, key) -> compose(sourceBucket, sources, targetBucket, key));
        session.fastPut("fileId", file.id());
        try {
            removeParts(uploadId, sourceBucket, parts);
        } catch (ResponseStatusException e) {
            // The canonical file is committed. Bucket expiration can remove leftover parts.
        }
    }

    @Override
    public void cancelUpload(String uploadId) {
        withLock(SESSION_PREFIX + "lock:" + uploadId, () -> {
            RMap<String, String> session = session(uploadId);
            var state = session.readAllMap();
            if (!state.isEmpty() && !state.containsKey("fileId")) {
                removeParts(uploadId, state.get("bucket"), uploadedParts(state));
                session.delete();
            }
            return null;
        });
    }

    /**
     * Publishes verified bytes once for both upload flows.
     *
     * @param sha256 verified file digest
     * @param size total file length
     * @param name original filename supplier
     * @param store object writer called only if the canonical object is absent
     * @return canonical file metadata
     */
    private FileMetaVO register(String sha256, long size, Supplier<String> name, BiConsumer<String, String> store) {
        return withLock(FILE_LOCK_PREFIX + sha256, () -> {
            FileMeta file = findByHash(sha256);
            if (file != null) {
                checkSize(file, size);
                if (!file.isArchived()) {
                    return FileMetaVO.from(file);
                }
                storeIfMissing(file.getBucket(), sha256, size, store);
                file.setArchived(false);
                update(file);
            } else {
                String originalName = name.get();
                storeIfMissing(bucket, sha256, size, store);
                file = new FileMeta();
                file.setSha256(sha256);
                file.setBucket(bucket);
                file.setSizeBytes(size);
                file.setOriginalName(originalName);
                file.setExtension(extension(originalName));
                file.setVerificationStatus(FileVerificationStatus.VERIFIED);
                repository.insert(file);
            }
            return FileMetaVO.from(file);
        });
    }

    /**
     * Serializes actions on the same upload session or canonical file.
     *
     * @param key distributed lock key
     * @param operation action to run while holding the lock
     * @param <T> result type
     * @return operation result
     */
    private <T> T withLock(String key, Supplier<T> operation) {
        RLock lock = redisson.getLock(key);
        try {
            if (!lock.tryLock(30, TimeUnit.SECONDS)) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "File upload is in progress; retry");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "File upload was interrupted", e);
        }
        try {
            return operation.get();
        } finally {
            lock.unlock();
        }
    }

    @Override
    public FileMeta get(String id) {
        FileMeta file = repository.selectById(id);
        if (file == null || file.isArchived()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "System file not found");
        }
        return file;
    }

    @Override
    public InputStream open(FileMeta file) {
        try {
            return storage.getObject(GetObjectRequest.builder().bucket(file.getBucket()).key(file.getSha256()).build());
        } catch (Exception e) {
            throw storageFailure(e);
        }
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void archive(String id) {
        String canonicalId = get(id).getId();
        lockForArchive(canonicalId);
        FileMeta file = repository.lockById(canonicalId);
        if (file == null || file.isArchived()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "System file not found");
        }
        if (references.hasActiveReferences(canonicalId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "System file is still in use");
        }
        // A committed business reference may still be waiting for its Kafka event.
        for (FileReferenceUsage source : referenceUsageSources) {
            Boolean inUse;
            try {
                inUse = source.hasActiveReferences(callerAuthorization(), canonicalId);
            } catch (RestClientException e) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Could not verify file references", e);
            }
            if (inUse == null) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Could not verify file references");
            }
            if (inUse) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "System file is still in use");
            }
        }
        file.setArchived(true);
        update(file);
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<FileReference> references(String id, boolean history, int pageNumber, int pageSize) {
        String tenant = SecurityUtils.getCurrentTenantId()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Tenant scope required"));
        FileMeta file = repository.selectById(id);
        if (file == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "System file not found");
        }
        var page = references.selectReferences(new PageDTO<>(pageNumber, pageSize), file.getId(), tenant, history);
        return PageResult.<FileReference>withPageRequest(pageNumber, pageSize)
                .total(page.getTotal()).elements(page.getRecords()).build();
    }

    /**
     * Serializes archive transactions with new business references.
     *
     * @param id canonical file identifier shared with reference producers
     */
    private void lockForArchive(String id) {
        var lock = redisson.getLock("orbit:file-reference:" + id);
        try {
            if (!lock.tryLock(10, TimeUnit.SECONDS)) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "File reference is being modified; retry");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "File archive was interrupted", e);
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                lock.unlock();
            }
        });
    }

    /**
     * Returns the caller's bearer authorization for live usage requests.
     *
     * @return the authorization header value
     */
    private static String callerAuthorization() {
        return SecurityUtils.getToken().map(token -> "Bearer " + token)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "User token required"));
    }

    /**
     * Persists an archive or restoration using optimistic locking.
     *
     * @param file modified file metadata
     */
    private void update(FileMeta file) {
        // The framework fills audit fields only when their values are absent.
        file.setUpdatedAt(null);
        file.setUpdatedBy(null);
        if (repository.updateById(file) != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "System file was modified; retry");
        }
    }

    /**
     * Finds the canonical metadata, including archived files.
     *
     * @param sha256 lowercase content digest
     * @return stored metadata or null
     */
    private FileMeta findByHash(String sha256) {
        return repository.selectOne(Wrappers.<FileMeta>lambdaQuery().eq(FileMeta::getSha256, sha256));
    }

    /**
     * Computes the digest without buffering the entire upload in memory.
     *
     * @param upload multipart file content
     * @return lowercase SHA-256 digest
     */
    private String hash(MultipartFile upload) {
        try (var input = new DigestInputStream(upload.getInputStream(), MessageDigest.getInstance("SHA-256"))) {
            input.transferTo(OutputStream.nullOutputStream());
            return HexFormat.of().formatHex(input.getMessageDigest().digest());
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not hash the uploaded file", e);
        }
    }

    /**
     * Reuses an object stored by a previous attempt before running the writer.
     *
     * @param targetBucket object bucket
     * @param sha256 content-addressed object key
     * @param size expected object length
     * @param store object writer
     */
    private void storeIfMissing(String targetBucket, String sha256, long size, BiConsumer<String, String> store) {
        try {
            var object = storage.headObject(HeadObjectRequest.builder().bucket(targetBucket).key(sha256).build());
            if (object.contentLength() != size) {
                throw new IllegalStateException("Stored system file size does not match its metadata");
            }
            return;
        } catch (S3Exception e) {
            if (e.statusCode() != 404) {
                throw storageFailure(e);
            }
        } catch (Exception e) {
            throw storageFailure(e);
        }
        store.accept(targetBucket, sha256);
    }

    /**
     * Writes one request body to object storage.
     *
     * @param part multipart request body
     * @param targetBucket destination bucket
     * @param key destination object key
     */
    private void putPart(MultipartFile part, String targetBucket, String key) {
        try {
            var request = PutObjectRequest.builder().bucket(targetBucket).key(key)
                    .contentType("application/octet-stream").build();
            storage.putObject(request, RequestBody.fromContentProvider(() -> {
                try {
                    return part.getInputStream();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }, part.getSize(), "application/octet-stream"));
        } catch (Exception e) {
            throw storageFailure(e);
        }
    }

    /**
     * Verifies the ordered byte stream before the parts become downloadable.
     *
     * @param uploadId session identifier
     * @param sourceBucket temporary object bucket
     * @param parts uploaded part numbers in ascending order
     * @param expectedSize declared file length
     * @param sha256 declared file digest
     * @param progress reports cumulative bytes read after each part
     * @return validated sources for server-side composition
     */
    private List<VerifiedPart> verifyParts(String uploadId, String sourceBucket, List<Integer> parts,
                                            long expectedSize, String sha256, LongConsumer progress) {
        List<VerifiedPart> sources = new ArrayList<>(parts.size());
        long bytes = 0;
        String digest;
        try {
            MessageDigest messageDigest = MessageDigest.getInstance("SHA-256");
            for (int part : parts) {
                String key = partKey(uploadId, part);
                try (var object = storage.getObject(
                        GetObjectRequest.builder().bucket(sourceBucket).key(key).build())) {
                    String eTag = object.response().eTag();
                    if (eTag == null || eTag.isBlank()) {
                        throw new IOException("Storage did not return an ETag for a temporary part");
                    }
                    var input = new DigestInputStream(object, messageDigest);
                    bytes += input.transferTo(OutputStream.nullOutputStream());
                    sources.add(new VerifiedPart(key, eTag));
                }
                progress.accept(bytes);
            }
            digest = HexFormat.of().formatHex(messageDigest.digest());
        } catch (Exception e) {
            throw storageFailure(e);
        }
        if (bytes != expectedSize || !sha256.equals(digest)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Uploaded parts do not match the file size or SHA-256");
        }
        return sources;
    }

    /** Identifies a temporary object and the exact version covered by digest verification. */
    private record VerifiedPart(String key, String eTag) {}

    /**
     * Assembles verified objects with SeaweedFS server-side multipart copy.
     *
     * @param sourceBucket temporary object bucket
     * @param sources verified parts in byte order
     * @param targetBucket destination bucket
     * @param key canonical object key
     */
    private void compose(String sourceBucket, List<VerifiedPart> sources, String targetBucket, String key) {
        String uploadId = null;
        try {
            uploadId = storage.createMultipartUpload(CreateMultipartUploadRequest.builder()
                    .bucket(targetBucket).key(key).contentType("application/octet-stream").build()).uploadId();
            List<CompletedPart> completed = new ArrayList<>(sources.size());
            for (int index = 0; index < sources.size(); index++) {
                VerifiedPart source = sources.get(index);
                int number = index + 1;
                var copy = storage.uploadPartCopy(UploadPartCopyRequest.builder()
                        .sourceBucket(sourceBucket).sourceKey(source.key()).copySourceIfMatch(source.eTag())
                        .destinationBucket(targetBucket).destinationKey(key).uploadId(uploadId)
                        .partNumber(number).build()).copyPartResult();
                if (copy == null || copy.eTag() == null || copy.eTag().isBlank()) {
                    throw new IllegalStateException("Storage did not return an ETag for a copied part");
                }
                completed.add(CompletedPart.builder().partNumber(number).eTag(copy.eTag()).build());
            }
            storage.completeMultipartUpload(CompleteMultipartUploadRequest.builder().bucket(targetBucket)
                    .key(key).uploadId(uploadId)
                    .multipartUpload(CompletedMultipartUpload.builder().parts(completed).build()).build());
        } catch (RuntimeException e) {
            if (uploadId != null) {
                try {
                    storage.abortMultipartUpload(AbortMultipartUploadRequest.builder().bucket(targetBucket)
                            .key(key).uploadId(uploadId).build());
                } catch (RuntimeException abortFailure) {
                    e.addSuppressed(abortFailure);
                }
            }
            throw storageFailure(e);
        }
    }

    /**
     * Removes acknowledged temporary parts in S3 delete batches.
     *
     * @param uploadId session identifier
     * @param sourceBucket temporary object bucket
     * @param parts acknowledged indices
     */
    private void removeParts(String uploadId, String sourceBucket, List<Integer> parts) {
        var objects = parts.stream()
                .map(part -> ObjectIdentifier.builder().key(partKey(uploadId, part)).build()).toList();
        try {
            for (int offset = 0; offset < objects.size(); offset += 1000) {
                var batch = objects.subList(offset, Math.min(offset + 1000, objects.size()));
                var result = storage.deleteObjects(DeleteObjectsRequest.builder().bucket(sourceBucket)
                        .delete(Delete.builder().objects(batch).quiet(true).build()).build());
                if (result.hasErrors()) {
                    throw new IllegalStateException("Temporary file part deletion failed: " + result.errors().getFirst().code());
                }
            }
        } catch (RuntimeException e) {
            throw storageFailure(e);
        }
    }

    /**
     * Opens the Redis state for an upload.
     *
     * @param uploadId session identifier
     * @return Redis map containing the session metadata and acknowledgements
     */
    private RMap<String, String> session(String uploadId) {
        return redisson.getMap(SESSION_PREFIX + uploadId, StringCodec.INSTANCE);
    }

    /**
     * Reads the current session or reports expiration.
     *
     * @param session Redis upload state
     * @return upload fields
     */
    private Map<String, String> readSession(RMap<String, String> session) {
        var state = session.readAllMap();
        if (state.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Upload session is missing or expired");
        }
        return state;
    }

    /**
     * Reads the server-acknowledged indices in content order.
     *
     * @param state current upload fields
     * @return sorted part numbers
     */
    private List<Integer> uploadedParts(Map<String, String> state) {
        return state.keySet().stream().filter(key -> key.startsWith(PART_FIELD_PREFIX))
                .map(key -> Integer.parseInt(key.substring(PART_FIELD_PREFIX.length()))).sorted().toList();
    }

    /**
     * Calculates how many fixed-size parts are needed.
     *
     * @param size file size in bytes
     * @return part count including the last part
     */
    private int partCount(long size) {
        return (int) Math.ceilDiv(size, PART_SIZE);
    }

    /**
     * Derives a temporary object key.
     *
     * @param uploadId session identifier
     * @param partNumber one-based part index
     * @return object key isolated from the canonical hash namespace
     */
    private String partKey(String uploadId, int partNumber) {
        return PART_PREFIX + uploadId + "/" + partNumber;
    }

    /**
     * Checks that the declared size agrees with canonical metadata.
     *
     * @param file matched file metadata
     * @param size declared file size
     */
    private void checkSize(FileMeta file, long size) {
        if (file.getSizeBytes() != size) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File length does not match the SHA-256 digest");
        }
    }

    /**
     * Derives a safe attachment name.
     *
     * @param submitted client-supplied filename
     * @return normalized attachment name
     */
    private String fileName(String submitted) {
        String name = submitted == null ? "" : submitted.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("\\p{Cntrl}", "").strip();
        if (name.length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File name exceeds 255 characters");
        }
        return name.isEmpty() || name.equals(".") || name.equals("..") ? "file" : name;
    }

    /**
     * Extracts the last extension from the canonical filename.
     *
     * @param name sanitized attachment name
     * @return lowercase extension, or null for names without an extension
     */
    private String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 && dot < name.length() - 1 ? name.substring(dot + 1).toLowerCase(Locale.ROOT) : null;
    }

    /**
     * Converts a storage failure into a client-facing error without exposing connection details.
     *
     * @param cause object storage error
     * @return service unavailable response exception
     */
    private ResponseStatusException storageFailure(Exception cause) {
        log.warn("System file storage operation failed", cause);
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "System file storage is unavailable");
    }
}
