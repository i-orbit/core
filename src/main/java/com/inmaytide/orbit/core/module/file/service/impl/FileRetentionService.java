package com.inmaytide.orbit.core.module.file.service.impl;

import com.inmaytide.orbit.core.module.file.repository.FileMetaRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** Finds stale files and optionally removes their stored contents. */
@Service
@ConditionalOnProperty(name = "application.file-library.enabled", havingValue = "true")
public class FileRetentionService {

    private static final Logger LOG = LoggerFactory.getLogger(FileRetentionService.class);
    private static final int BATCH_SIZE = 200;

    private final FileMetaRepository repository;
    private final FileMetaServiceImpl files;
    private final long retentionDays;
    private final boolean deleteEnabled;

    /**
     * Configures the retention scan for the local repository and file service.
     *
     * @param repository file metadata repository
     * @param files file service that rechecks and locks candidates before deletion
     * @param retentionDays number of days to retain files after activity
     * @param deleteEnabled whether the job may remove bytes
     */
    public FileRetentionService(FileMetaRepository repository, FileMetaServiceImpl files,
                            @Value("${application.file-library.retention.days:30}") long retentionDays,
                            @Value("${application.file-library.retention.delete-enabled:false}") boolean deleteEnabled) {
        if (retentionDays < 1) {
            throw new IllegalArgumentException("File retention days must be positive");
        }
        this.repository = repository;
        this.files = files;
        this.retentionDays = retentionDays;
        this.deleteEnabled = deleteEnabled;
    }

    /** Scans one bounded batch and retries failed deletions on the next scheduled run. */
    public void scan() {
        Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);
        var candidates = repository.retentionCandidates(cutoff, BATCH_SIZE);
        if (!deleteEnabled) {
            LOG.info("File retention preview found {} candidates before {}: {}", candidates.size(), cutoff,
                    candidates.stream().map(file -> file.getId()).toList());
            return;
        }
        for (var candidate : candidates) {
            try {
                if (files.purge(candidate, cutoff)) {
                    LOG.info("Removed unused file content for {}", candidate.getId());
                }
            } catch (RuntimeException e) {
                LOG.warn("Could not remove file content for {}; the retention job will retry", candidate.getId(), e);
            }
        }
    }
}
