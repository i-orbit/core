package com.inmaytide.orbit.core.configuration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.util.Assert;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

import java.net.URI;

/** Configures the private object store for the system file library. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "application.file-library.enabled", havingValue = "true")
public class FileLibraryConfiguration {

    /**
     * Creates a client scoped to the configured storage credentials.
     *
     * @param endpoint SeaweedFS S3 endpoint
     * @param accessKey SeaweedFS S3 access key
     * @param secretKey SeaweedFS S3 secret key
     * @param region signing region for the gateway
     * @return configured SeaweedFS S3 client
     */
    @Bean
    public S3Client fileMetaS3Client(
            @Value("${application.file-library.endpoint}") String endpoint,
            @Value("${application.file-library.access-key}") String accessKey,
            @Value("${application.file-library.secret-key}") String secretKey,
            @Value("${application.file-library.region}") String region) {
        Assert.hasText(endpoint, "A system file SeaweedFS S3 endpoint is required");
        Assert.hasText(accessKey, "A system file SeaweedFS S3 access key is required");
        Assert.hasText(secretKey, "A system file SeaweedFS S3 secret key is required");
        return S3Client.builder()
                .endpointOverride(URI.create(endpoint))
                .region(Region.of(region))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey)))
                .forcePathStyle(true)
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                .build();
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
