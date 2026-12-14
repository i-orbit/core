package com.inmaytide.orbit.core.module.system.file.service;

import com.inmaytide.orbit.core.module.file.domain.FileMeta;
import com.inmaytide.orbit.core.module.file.domain.FileUploadStatus;
import com.inmaytide.orbit.core.module.file.domain.FileVerificationStatus;
import com.inmaytide.orbit.core.module.file.repository.FileMetaRepository;
import com.inmaytide.orbit.core.module.file.service.FileMetaService;
import com.inmaytide.orbit.core.module.file.service.impl.FileMetaServiceImpl;
import io.minio.ComposeObjectArgs;
import io.minio.GetObjectArgs;
import io.minio.GetObjectResponse;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectsArgs;
import io.minio.StatObjectArgs;
import io.minio.errors.ErrorResponseException;
import io.minio.messages.ErrorResponse;
import okhttp3.Headers;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.redisson.api.RLock;
import org.redisson.api.RMap;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SystemFileServiceTest {

    private static final String HASH = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private final FileMetaRepository repository = mock(FileMetaRepository.class);
    private final MinioClient minio = mock(MinioClient.class);
    private final RedissonClient redisson = mock(RedissonClient.class);
    private final FileMetaService service = new FileMetaServiceImpl(repository, minio, redisson, "files", Runnable::run);
    private final MockMultipartFile upload = new MockMultipartFile(
            "file", "test.txt", "text/plain", "abc".getBytes(StandardCharsets.UTF_8));

    /** Verifies that a hash lookup returns metadata without contacting storage. */
    @Test
    void matchReturnsExistingMetadataWithoutAccessingStorage() {
        FileMeta file = new FileMeta();
        file.setId("existing");
        file.setSha256(HASH);
        file.setSizeBytes(3);
        when(repository.selectOne(any())).thenReturn(file);

        assertEquals("existing", service.match(HASH.toUpperCase(Locale.ROOT)).id());
        verifyNoInteractions(minio, redisson);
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
        verifyNoInteractions(minio);
        verify(lock).unlock();
    }

    /** Verifies that new content uses its server-computed digest as the object key. */
    @Test
    void newContentIsStoredUnderItsComputedHash() throws Exception {
        RLock lock = acquireHashLock();
        ErrorResponseException missingObject = mock(ErrorResponseException.class);
        ErrorResponse response = mock(ErrorResponse.class);
        when(missingObject.errorResponse()).thenReturn(response);
        when(response.code()).thenReturn("NoSuchKey");
        when(minio.statObject(any(StatObjectArgs.class))).thenThrow(missingObject);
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
        var put = ArgumentCaptor.forClass(PutObjectArgs.class);
        verify(minio).putObject(put.capture());
        assertEquals(HASH, put.getValue().object());
        assertEquals("files", put.getValue().bucket());
        verify(lock).unlock();
    }

    /** Verifies that a mismatched digest fails before lookup or storage. */
    @Test
    void mismatchedClientHashIsRejectedBeforeStorageOrLookup() {
        var exception = assertThrows(ResponseStatusException.class, () -> service.upload(upload, "0".repeat(64)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verifyNoInteractions(repository, minio, redisson);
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
        var splitService = new FileMetaServiceImpl(repository, minio, redisson, "files", queue::add);
        useUploadSession(state);

        String prefix = "system-file-uploads/session/";
        when(minio.getObject(any(GetObjectArgs.class))).thenAnswer(call -> {
            GetObjectArgs args = call.getArgument(0);
            byte[] body = (prefix + "1").equals(args.object()) ? first : last;
            return new GetObjectResponse(new Headers.Builder().build(), "files", null, args.object(),
                    new ByteArrayInputStream(body));
        });
        ErrorResponseException missingObject = mock(ErrorResponseException.class);
        ErrorResponse response = mock(ErrorResponse.class);
        when(missingObject.errorResponse()).thenReturn(response);
        when(response.code()).thenReturn("NoSuchKey");
        when(minio.statObject(any(StatObjectArgs.class))).thenThrow(missingObject);
        when(minio.removeObjects(any(RemoveObjectsArgs.class))).thenReturn(List.of());
        when(repository.insert(any(FileMeta.class))).thenAnswer(call -> {
            FileMeta file = call.getArgument(0);
            file.setId("created");
            when(repository.selectById("created")).thenReturn(file);
            return 1;
        });

        var pending = splitService.completeUpload("session");

        assertEquals(FileUploadStatus.Phase.VERIFYING, pending.phase());
        assertEquals(List.of(1, 2), pending.uploadedParts());
        verifyNoInteractions(minio);
        queue.remove().run();

        var completed = splitService.uploadStatus("session");
        assertEquals(FileUploadStatus.Phase.COMPLETED, completed.phase());
        assertEquals(first.length + last.length, completed.verifiedBytes());
        assertEquals("created", completed.file().id());
        assertEquals("zip", completed.file().extension());
        assertEquals(FileVerificationStatus.VERIFIED, completed.file().verificationStatus());
        var compose = ArgumentCaptor.forClass(ComposeObjectArgs.class);
        verify(minio).composeObject(compose.capture());
        assertEquals(hash, compose.getValue().object());
        assertEquals(List.of(prefix + "1", prefix + "2"), compose.getValue().sources().stream()
                .map(source -> source.object()).toList());
        assertEquals(FileUploadStatus.Phase.COMPLETED, splitService.completeUpload("session").phase());
    }

    /** Verifies that a digest mismatch leaves the session available for correction without publishing a file. */
    @Test
    void splitCompletionRejectsBytesThatDoNotMatchTheDeclaredHash() throws Exception {
        var state = new HashMap<>(Map.of("name", "test.txt", "size", "3", "sha256", "0".repeat(64),
                "bucket", "files", "part:1", "1"));
        useUploadSession(state);
        when(minio.getObject(any(GetObjectArgs.class))).thenReturn(new GetObjectResponse(
                new Headers.Builder().build(), "files", null, "system-file-uploads/session/1",
                new ByteArrayInputStream("abc".getBytes(StandardCharsets.UTF_8))));

        var status = service.completeUpload("session");

        assertEquals(FileUploadStatus.Phase.FAILED, status.phase());
        assertEquals("Uploaded parts do not match the file size or SHA-256", status.failure());
        assertEquals(List.of(1), status.uploadedParts());
        verify(minio, never()).composeObject(any());
        verifyNoInteractions(repository);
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
