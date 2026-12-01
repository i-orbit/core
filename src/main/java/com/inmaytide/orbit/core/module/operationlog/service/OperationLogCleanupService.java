package com.inmaytide.orbit.core.module.operationlog.service;

/**
 * @author inmaytide
 * @since 2026/12/1
 */
public interface OperationLogCleanupService {

    /**
     * 按租户配置的保留天数清理操作日志
     *
     * @return 删除的记录数
     */
    int cleanup();

}
