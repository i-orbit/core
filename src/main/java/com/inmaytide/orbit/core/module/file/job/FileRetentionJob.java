package com.inmaytide.orbit.core.module.file.job;

import com.inmaytide.orbit.core.module.file.service.impl.FileRetentionService;
import com.inmaytide.orbit.framework.scheduler.AbstractJob;
import org.apache.commons.lang3.time.StopWatch;
import org.quartz.JobExecutionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;

/** Runs the file retention scan through the shared Quartz scheduler. */
public class FileRetentionJob extends AbstractJob {

    private static final Logger LOG = LoggerFactory.getLogger(FileRetentionJob.class);

    @Autowired
    private ObjectProvider<FileRetentionService> retentionService;

    /** Returns the stable identifier of the scheduler parameter row. */
    @Override
    public String getId() {
        return "01a0adbf831a7c92a5e8d416b7f039ce";
    }

    /** Returns the logger used by the shared execution lifecycle. */
    @Override
    public Logger getLogger() {
        return LOG;
    }

    /** Runs the retention service for this dispatch when the file library is enabled. */
    @Override
    protected void exec(JobExecutionContext context, StopWatch stopWatch) {
        FileRetentionService service = retentionService.getIfAvailable();
        if (service == null) {
            LOG.info("File retention skipped because the file library is disabled");
            return;
        }
        service.scan();
    }
}
