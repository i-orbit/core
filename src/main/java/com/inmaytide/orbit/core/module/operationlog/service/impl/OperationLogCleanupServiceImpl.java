package com.inmaytide.orbit.core.module.operationlog.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.inmaytide.orbit.core.module.operationlog.domain.OperationLog;
import com.inmaytide.orbit.core.module.operationlog.repository.OperationLogRepository;
import com.inmaytide.orbit.core.module.operationlog.service.OperationLogCleanupService;
import com.inmaytide.orbit.core.module.system.property.service.SystemPropertyService;
import com.inmaytide.orbit.framework.core.constants.SystemPropertyKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * @author inmaytide
 * @since 2026/12/1
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OperationLogCleanupServiceImpl implements OperationLogCleanupService {

    private static final int DEFAULT_RETENTION_DAYS = 180;

    private final OperationLogRepository repository;

    private final SystemPropertyService systemPropertyService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int cleanup() {
        Map<String, String> configured = systemPropertyService.findValuesByKey(SystemPropertyKeys.OPERATION_LOG_RETENTION_DAYS);
        int globalRetentionDays = resolveRetentionDays(configured.get(SystemPropertyService.GLOBAL_TENANT_ID), DEFAULT_RETENTION_DAYS, "global");
        List<String> tenantIds = repository.selectDistinctTenantIds();
        if (tenantIds.isEmpty()) {
            log.info("Operation log cleanup skipped because no operation logs exist");
            return 0;
        }
        Instant now = Instant.now();
        Map<Instant, List<String>> cutoffGroups = new LinkedHashMap<>();
        Instant nullTenantCutoff = null;
        for (String tenantId : tenantIds) {
            int retentionDays = tenantId == null
                    ? globalRetentionDays
                    : resolveRetentionDays(configured.get(tenantId), globalRetentionDays, tenantId);
            Instant cutoff = now.minus(retentionDays, ChronoUnit.DAYS);
            if (tenantId == null) {
                nullTenantCutoff = cutoff;
            } else {
                cutoffGroups.computeIfAbsent(cutoff, key -> new ArrayList<>()).add(tenantId);
            }
        }
        Instant nullCutoff = nullTenantCutoff;
        if (cutoffGroups.isEmpty() && nullCutoff == null) {
            return 0;
        }
        LambdaQueryWrapper<OperationLog> wrapper = Wrappers.lambdaQuery();
        wrapper.and(outer -> {
            boolean first = true;
            for (Map.Entry<Instant, List<String>> entry : cutoffGroups.entrySet()) {
                if (!first) {
                    outer.or();
                }
                Instant cutoff = entry.getKey();
                List<String> ids = entry.getValue();
                outer.and(inner -> inner.in(OperationLog::getTenantId, ids)
                        .lt(OperationLog::getOperatedAt, cutoff));
                first = false;
            }
            if (nullCutoff != null) {
                if (!first) {
                    outer.or();
                }
                outer.and(inner -> inner.isNull(OperationLog::getTenantId)
                        .lt(OperationLog::getOperatedAt, nullCutoff));
            }
        });
        int deleted = repository.delete(wrapper);
        int groupCount = cutoffGroups.size() + (nullCutoff == null ? 0 : 1);
        log.info("Operation log cleanup finished, tenants = {}, cutoff groups = {}, deleted = {}",
                tenantIds.size(), groupCount, deleted);
        return deleted;
    }

    private int resolveRetentionDays(String value, int fallback, String scope) {
        if (StringUtils.isBlank(value)) {
            return fallback;
        }
        try {
            int days = Integer.parseInt(value.trim());
            if (days <= 0) {
                throw new NumberFormatException();
            }
            return days;
        } catch (NumberFormatException e) {
            log.warn("Invalid operation log retention days [tenant = \"{}\", value = \"{}\"], fallback to {} day(s)",
                    scope, value, fallback);
            return fallback;
        }
    }

}
