package com.inmaytide.orbit.core.module.system.file.service;

import com.inmaytide.orbit.core.module.file.domain.FileMeta;
import com.inmaytide.orbit.core.module.file.domain.FileUploadStatus;
import com.inmaytide.orbit.core.module.file.domain.FileVerificationStatus;
import com.inmaytide.orbit.core.module.file.repository.FileMetaRepository;
import com.inmaytide.orbit.core.module.file.repository.FileReferenceRepository;
import com.inmaytide.orbit.core.module.file.service.impl.FileMetaServiceImpl;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.redisson.api.RLock;
import org.redisson.api.RReadWriteLock;
import org.redisson.api.RMap;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.AbortMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompletedPart;
import software.amazon.awssdk.services.s3.model.CopyPartResult;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadResponse;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectsResponse;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.UploadPartCopyRequest;
import software.amazon.awssdk.services.s3.model.UploadPartCopyResponse;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SystemFileServiceTest {

    private static final String HASH = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private final FileMetaRepository repository = mock(FileMetaRepository.class);
    private final FileReferenceRepository fileReferences = mock(FileReferenceRepository.class);
    private final S3Client storage = mock(S3Client.class);
    private final RedissonClient redisson = mock(RedissonClient.class);
    private final FileMetaServiceImpl service = new FileMetaServiceImpl(repository, fileReferences, storage, redisson, "files", Runnable::run);
    private final MockMultipartFile upload = new MockMultipartFile(
            "file", "test.txt", "text/plain", "abc".getBytes(StandardCharsets.UTF_8));

    /** Verifies that a successful download refreshes the file's last access time. */
    @Test
    void openingFileRecordsAccess() throws Exception {
        FileMeta file = new FileMeta();
        file.setId("file");
        file.setBucket("files");
        file.setSha256(HASH);
        when(repository.selectById("file")).thenReturn(file);
        var read = mockContentLock().readLock();
        when(storage.getObject(any(GetObjectRequest.class))).thenReturn(
                new ResponseInputStream<>(GetObjectResponse.builder().build(),
                        new ByteArrayInputStream(new byte[]{1})));

        try (var stream = service.open(file)) {
            assertEquals(1, stream.read());
        }
        verify(redisson, never()).getLock(anyString());
        var order = org.mockito.Mockito.inOrder(read, repository, storage);
        order.verify(read).tryLock(30, TimeUnit.SECONDS);
        order.verify(repository).selectById("file");
        order.verify(storage).getObject(any(GetObjectRequest.class));
        order.verify(repository).recordAccess("file");
        order.verify(read).unlock();
    }

    /** Verifies that a failed eligibility recheck skips object deletion. */
    @Test
    void cleanupSkipsFilesThatAreNoLongerEligible() throws Exception {
        FileMeta file = new FileMeta();
        file.setId("file");
        file.setSha256(HASH);
        mockLock("orbit:core:system-file:" + HASH);
        mockLock("orbit:file-reference:file");
        var write = mockContentLock().writeLock();
        var cutoff = Instant.parse("2026-11-15T00:00:00Z");
        when(repository.claimForCleanup("file", cutoff)).thenReturn(0);

        assertEquals(false, service.purge(file, cutoff));
        verify(write).unlock();
        verifyNoInteractions(storage);
        verify(repository, never()).markContentPurged("file");
    }

    /** Confirms that eligible bytes are removed before the purge is marked complete. */
    @Test
    void cleanupDeletesEligibleContent() throws Exception {
        FileMeta file = new FileMeta();
        file.setId("file");
        file.setBucket("files");
        file.setSha256(HASH);
        mockLock("orbit:core:system-file:" + HASH);
        mockLock("orbit:file-reference:file");
        var write = mockContentLock().writeLock();
        var cutoff = Instant.parse("2026-11-15T00:00:00Z");
        when(repository.claimForCleanup("file", cutoff)).thenReturn(1);

        assertEquals(true, service.purge(file, cutoff));
        var order = org.mockito.Mockito.inOrder(write, repository, storage);
        order.verify(write).tryLock(30, TimeUnit.SECONDS);
        order.verify(repository).claimForCleanup("file", cutoff);
        order.verify(storage).deleteObject(DeleteObjectRequest.builder().bucket("files").key(HASH).build());
        order.verify(repository).markContentPurged("file");
        order.verify(write).unlock();
    }

    /** Returns a file lock with separately observable read and write handles. */
    private RReadWriteLock mockContentLock() throws InterruptedException {
        var lock = mock(RReadWriteLock.class);
        when(redisson.getReadWriteLock("orbit:core:file-content:file")).thenReturn(lock);
        when(lock.readLock()).thenReturn(mock(RLock.class));
        when(lock.writeLock()).thenReturn(mock(RLock.class));
        when(lock.readLock().tryLock(30, TimeUnit.SECONDS)).thenReturn(true);
        when(lock.writeLock().tryLock(30, TimeUnit.SECONDS)).thenReturn(true);
        return lock;
    }

    /** Supplies an acquired file lock for the given key. */
    private void mockLock(String key) throws InterruptedException {
        var lock = mock(RLock.class);
        when(redisson.getLock(key)).thenReturn(lock);
        when(lock.tryLock(30, TimeUnit.SECONDS)).thenReturn(true);
    }

    /** Verifies that a hash lookup returns metadata without contacting storage. */
    @Test
    void matchReturnsExistingMetadataWithoutAccessingStorage() {
        FileMeta file = new FileMeta();
        file.setId("existing");
        file.setSha256(HASH);
        file.setSizeBytes(3);
        when(repository.selectOne(any())).thenReturn(file);

        assertEquals("existing", service.match(HASH.toUpperCase(Locale.ROOT)).id());
        verifyNoInteractions(storage, redisson);
    }

    /** Verifies that duplicate multipart content skips object writes. */
    @Test
    void duplicateMultipartUploadSkipsStorage() throws Exception {
        RLock lock = acquireHashLock();
        FileMeta file = new FileMeta();
        file.setId("existing");
        file.setSha256(HASH);
        file.setSizeBytes(3);
        when(repository.selectOne(any())).thenReturn(file);

        assertEquals("existing", service.upload(upload, null).id());
        verifyNoInteractions(storage);
        verify(lock).unlock();
    }

    /** Verifies that new content uses its server-computed digest as the object key. */
    @Test
    void newContentIsStoredUnderItsComputedHash() throws Exception {
        RLock lock = acquireHashLock();
        when(storage.headObject(any(HeadObjectRequest.class))).thenThrow(S3Exception.builder().statusCode(404).build());
        when(repository.insert(any(FileMeta.class))).thenAnswer(call -> {
            FileMeta file = call.getArgument(0);
            file.setId("created");
            return 1;
        });

        var result = service.upload(upload, HASH);

        assertEquals("created", result.id());
        assertEquals(HASH, result.sha256());
        assertEquals(3, result.sizeBytes());
        assertEquals("txt", result.extension());
        assertEquals(FileVerificationStatus.VERIFIED, result.verificationStatus());
        var put = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(storage).putObject(put.capture(), any(RequestBody.class));
        assertEquals(HASH, put.getValue().key());
        assertEquals("files", put.getValue().bucket());
        verify(lock).unlock();
    }

    /** Verifies that a mismatched digest fails before lookup or storage. */
    @Test
    void mismatchedClientHashIsRejectedBeforeStorageOrLookup() {
        var exception = assertThrows(ResponseStatusException.class, () -> service.upload(upload, "0".repeat(64)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verifyNoInteractions(repository, storage, redisson);
    }

    /** Verifies that a full-file digest is checked in part order before publication. */
    @Test
    void splitCompletionRunsInBackgroundAndComposesVerifiedPartsInOrder() throws Exception {
        byte[] first = new byte[16 * 1024 * 1024];
        byte[] last = "abc".getBytes(StandardCharsets.UTF_8);
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        digest.update(first);
        String hash = HexFormat.of().formatHex(digest.digest(last));
        var state = new HashMap<>(Map.of("name", "archive.ZIP", "size", Long.toString(first.length + last.length),
                "sha256", hash, "bucket", "files", "part:2", "1", "part:1", "1"));
        var queue = new ArrayDeque<Runnable>();
        var splitService = new FileMetaServiceImpl(repository, fileReferences, storage, redisson, "files", queue::add);
        useUploadSession(state);

        String prefix = "system-file-uploads/session/";
        when(storage.getObject(any(GetObjectRequest.class))).thenAnswer(call -> {
            GetObjectRequest args = call.getArgument(0);
            byte[] body = (prefix + "1").equals(args.key()) ? first : last;
            return new ResponseInputStream<>(GetObjectResponse.builder().eTag(args.key()).build(),
                    new ByteArrayInputStream(body));
        });
        when(storage.headObject(any(HeadObjectRequest.class))).thenThrow(S3Exception.builder().statusCode(404).build());
        when(storage.createMultipartUpload(any(CreateMultipartUploadRequest.class)))
                .thenReturn(CreateMultipartUploadResponse.builder().uploadId("assembly").build());
        when(storage.uploadPartCopy(any(UploadPartCopyRequest.class))).thenAnswer(call -> {
            UploadPartCopyRequest request = call.getArgument(0);
            return UploadPartCopyResponse.builder().copyPartResult(
                    CopyPartResult.builder().eTag("copied-" + request.partNumber()).build()).build();
        });
        when(storage.deleteObjects(any(DeleteObjectsRequest.class))).thenReturn(DeleteObjectsResponse.builder().build());
        when(repository.insert(any(FileMeta.class))).thenAnswer(call -> {
            FileMeta file = call.getArgument(0);
            file.setId("created");
            when(repository.selectById("created")).thenReturn(file);
            return 1;
        });

        var pending = splitService.completeUpload("session");

        assertEquals(FileUploadStatus.Phase.VERIFYING, pending.phase());
        assertEquals(List.of(1, 2), pending.uploadedParts());
        verifyNoInteractions(storage);
        queue.remove().run();

        var completed = splitService.uploadStatus("session");
        assertEquals(FileUploadStatus.Phase.COMPLETED, completed.phase());
        assertEquals(first.length + last.length, completed.verifiedBytes());
        assertEquals("created", completed.file().id());
        assertEquals("zip", completed.file().extension());
        assertEquals(FileVerificationStatus.VERIFIED, completed.file().verificationStatus());
        var copies = ArgumentCaptor.forClass(UploadPartCopyRequest.class);
        verify(storage, times(2)).uploadPartCopy(copies.capture());
        assertEquals(List.of(prefix + "1", prefix + "2"),
                copies.getAllValues().stream().map(UploadPartCopyRequest::sourceKey).toList());
        assertEquals(List.of(prefix + "1", prefix + "2"),
                copies.getAllValues().stream().map(UploadPartCopyRequest::copySourceIfMatch).toList());
        var complete = ArgumentCaptor.forClass(CompleteMultipartUploadRequest.class);
        verify(storage).completeMultipartUpload(complete.capture());
        assertEquals(hash, complete.getValue().key());
        assertEquals(List.of("copied-1", "copied-2"), complete.getValue().multipartUpload().parts().stream()
                .map(CompletedPart::eTag).toList());
        assertEquals(FileUploadStatus.Phase.COMPLETED, splitService.completeUpload("session").phase());
    }

    /** Verifies that a digest mismatch leaves the session available for correction without publishing a file. */
    @Test
    void splitCompletionRejectsBytesThatDoNotMatchTheDeclaredHash() throws Exception {
        var state = new HashMap<>(Map.of("name", "test.txt", "size", "3", "sha256", "0".repeat(64),
                "bucket", "files", "part:1", "1"));
        useUploadSession(state);
        when(storage.getObject(any(GetObjectRequest.class))).thenReturn(new ResponseInputStream<>(
                GetObjectResponse.builder().eTag("part").build(),
                new ByteArrayInputStream("abc".getBytes(StandardCharsets.UTF_8))));

        var status = service.completeUpload("session");

        assertEquals(FileUploadStatus.Phase.FAILED, status.phase());
        assertEquals("Uploaded parts do not match the file size or SHA-256", status.failure());
        assertEquals(List.of(1), status.uploadedParts());
        verify(storage, never()).createMultipartUpload(any(CreateMultipartUploadRequest.class));
        verifyNoInteractions(repository);
    }

    /** Verifies that a failed copy aborts assembly and leaves the staged bytes available for retry. */
    @Test
    void splitCompletionAbortsTheDestinationUploadIfCopyFails() throws Exception {
        var state = new HashMap<>(Map.of("name", "test.txt", "size", "3", "sha256", HASH,
                "bucket", "files", "part:1", "1"));
        useUploadSession(state);
        when(storage.getObject(any(GetObjectRequest.class))).thenReturn(new ResponseInputStream<>(
                GetObjectResponse.builder().eTag("part").build(),
                new ByteArrayInputStream("abc".getBytes(StandardCharsets.UTF_8))));
        when(storage.headObject(any(HeadObjectRequest.class))).thenThrow(S3Exception.builder().statusCode(404).build());
        when(storage.createMultipartUpload(any(CreateMultipartUploadRequest.class)))
                .thenReturn(CreateMultipartUploadResponse.builder().uploadId("assembly").build());
        when(storage.uploadPartCopy(any(UploadPartCopyRequest.class))).thenThrow(S3Exception.builder().statusCode(412).build());

        assertEquals(FileUploadStatus.Phase.FAILED, service.completeUpload("session").phase());

        var abort = ArgumentCaptor.forClass(AbortMultipartUploadRequest.class);
        verify(storage).abortMultipartUpload(abort.capture());
        assertEquals("assembly", abort.getValue().uploadId());
        assertEquals(HASH, abort.getValue().key());
        verify(storage, never()).deleteObjects(any(DeleteObjectsRequest.class));
        verify(repository, never()).insert(any(FileMeta.class));
    }

    /**
     * Backs the session mock with mutable state to exercise polling and completion.
     *
     * @param state upload fields
     * @throws InterruptedException if simulated lock acquisition is interrupted
     */
    @SuppressWarnings("unchecked")
    private void useUploadSession(Map<String, String> state) throws InterruptedException {
        RMap<String, String> session = mock(RMap.class);
        when(redisson.<String, String>getMap("orbit:core:system-file-upload:session", StringCodec.INSTANCE))
                .thenReturn(session);
        when(session.readAllMap()).thenAnswer(call -> Map.copyOf(state));
        when(session.fastPut(anyString(), anyString())).thenAnswer(call ->
                state.put(call.getArgument(0), call.getArgument(1)) == null);
        when(session.remove(anyString(), anyString())).thenAnswer(call ->
                state.remove(call.getArgument(0), call.getArgument(1)));
        RLock lock = mock(RLock.class);
        when(redisson.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock()).thenReturn(true);
        when(lock.tryLock(30, TimeUnit.SECONDS)).thenReturn(true);
    }

    /**
     * Sets up the lock used for the known test digest.
     *
     * @return acquired lock mock
     * @throws InterruptedException if lock acquisition is interrupted
     */
    private RLock acquireHashLock() throws InterruptedException {
        RLock lock = mock(RLock.class);
        when(redisson.getLock("orbit:core:system-file:" + HASH)).thenReturn(lock);
        when(lock.tryLock(30, TimeUnit.SECONDS)).thenReturn(true);
        return lock;
    }
}
