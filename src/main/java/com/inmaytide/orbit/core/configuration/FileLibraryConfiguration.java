package com.inmaytide.orbit.core.configuration;

import io.minio.MinioClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.util.Assert;

/** Configures the private object store for the system file library. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "application.file-library.enabled", havingValue = "true")
public class FileLibraryConfiguration {

    /**
     * Creates a client scoped to the configured storage credentials.
     *
     * @param endpoint MinIO endpoint
     * @param accessKey MinIO access key
     * @param secretKey MinIO secret key
     * @return configured MinIO client
     */
    @Bean
    public MinioClient fileMetaMinioClient(
            @Value("${application.file-library.endpoint}") String endpoint,
            @Value("${application.file-library.access-key}") String accessKey,
            @Value("${application.file-library.secret-key}") String secretKey) {
        Assert.hasText(endpoint, "A system file MinIO endpoint is required");
        Assert.hasText(accessKey, "A system file MinIO access key is required");
        Assert.hasText(secretKey, "A system file MinIO secret key is required");
        return MinioClient.builder().endpoint(endpoint).credentials(accessKey, secretKey).build();
    }

    /**
     * Bounds storage reads and digest computations across large upload completions.
     *
     * @return managed file verification executor
     */
    @Bean(defaultCandidate = false)
    public ThreadPoolTaskExecutor fileMetaVerificationExecutor() {
        var executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(8);
        executor.setThreadNamePrefix("system-file-verify-");
        return executor;
    }
}
