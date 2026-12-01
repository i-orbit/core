package com.inmaytide.orbit.core.module.operationlog.job;

import com.inmaytide.orbit.core.module.operationlog.service.OperationLogCleanupService;
import com.inmaytide.orbit.framework.scheduler.AbstractJob;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.time.StopWatch;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 操作日志定时清理任务
 *
 * @author inmaytide
 * @since 2026/12/1
 */
@Slf4j
@DisallowConcurrentExecution
public class OperationLogCleanupJob extends AbstractJob {

    @Autowired
    private OperationLogCleanupService cleanupService;

    @Override
    public String getId() {
        return "01a2306f27a37008a016b8bf5a8f86fc";
    }

    @Override
    public Logger getLogger() {
        return log;
    }

    @Override
    public String getName() {
        return "operation-log-cleanup";
    }

    @Override
    protected void exec(JobExecutionContext context, StopWatch stopWatch) {
        int deleted = cleanupService.cleanup();
        log.info("Operation log cleanup removed {} record(s)", deleted);
    }

}
