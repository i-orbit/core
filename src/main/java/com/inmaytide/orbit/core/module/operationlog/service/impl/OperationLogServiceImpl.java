package com.inmaytide.orbit.core.module.operationlog.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.PageDTO;
import com.inmaytide.orbit.core.module.operationlog.converter.OperationLogConverter;
import com.inmaytide.orbit.core.module.operationlog.domain.OperationLog;
import com.inmaytide.orbit.core.module.operationlog.domain.OperationLogQuery;
import com.inmaytide.orbit.core.module.operationlog.domain.OperationLogVO;
import com.inmaytide.orbit.core.module.operationlog.repository.OperationLogRepository;
import com.inmaytide.orbit.core.module.operationlog.service.OperationLogService;
import com.inmaytide.orbit.framework.clients.module.iam.api.UserService;
import com.inmaytide.orbit.framework.core.domain.dto.PageResult;
import com.inmaytide.orbit.framework.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * @author inmaytide
 * @since 2026/11/12
 */
@Service
@RequiredArgsConstructor
public class OperationLogServiceImpl implements OperationLogService {

    // Retain the original audit rows and match both spellings during rolling upgrades.
    private static final Map<String, String> LEGACY_TYPES = Map.ofEntries(
            Map.entry("area", "AREA"), Map.entry("position", "POSITION"), Map.entry("User", "USER"),
            Map.entry("UserGroup", "USER_GROUP"), Map.entry("Tenant", "TENANT"), Map.entry("TenantOrder", "TENANT_ORDER"),
            Map.entry("Menu", "MENU"), Map.entry("StandardMenu", "STANDARD_MENU"), Map.entry("Module", "MODULE"),
            Map.entry("Role", "ROLE"), Map.entry("Organization", "ORGANIZATION"), Map.entry("Dictionary", "DICTIONARY"),
            Map.entry("OperationLog", "OPERATION_LOG"), Map.entry("SystemProperty", "SYSTEM_PROPERTY"),
            Map.entry("Message", "MESSAGE"));

    /** Returns the current code for a historical audit type, preserving unknown and missing codes. */
    static String canonicalType(String type) {
        return type == null ? null : LEGACY_TYPES.getOrDefault(type, type);
    }

    private final OperationLogRepository repository;

    private final OperationLogConverter converter;

    private final UserService userService;

    @Override
    public void create(OperationLog inst) {
        inst.setCreatedAt(Instant.now());
        repository.insert(inst);
    }

    @Override
    public void batchCreate(List<OperationLog> instances) {
        if (instances == null || instances.isEmpty()) {
            return;
        }
        final Instant now = Instant.now();
        instances.forEach(e -> e.setCreatedAt(now));
        repository.insert(instances);
    }

    @Override
    public PageResult<OperationLogVO> list(OperationLogQuery query) {
        LambdaQueryWrapper<OperationLog> wrapper = new LambdaQueryWrapper<>();
        SecurityUtils.getCurrentAuthenticatedUser().ifPresent(user -> wrapper.eq(OperationLog::getTenantId, user.getTenantId()));
        wrapper.eq(query.getSource() != null, OperationLog::getSource, query.getSource());
        String type = canonicalType(query.getBusinessType());
        if (type != null && !type.isBlank()) {
            var codes = new java.util.ArrayList<String>();
            codes.add(type);
            LEGACY_TYPES.forEach((legacy, code) -> {
                if (code.equals(type)) codes.add(legacy);
            });
            wrapper.in(OperationLog::getBusinessType, codes);
        }
        wrapper.eq(query.getBusinessId() != null, OperationLog::getBusinessId, query.getBusinessId());
        wrapper.orderByDesc(OperationLog::getOperatedAt);
        PageDTO<OperationLog> page = repository.selectPage(new PageDTO<>(query.getPageNumber(), query.getPageSize()), wrapper);

        Map<String, String> usernames = userService.findNamesByIds(page.getRecords().stream().map(OperationLog::getOperatedBy).toList());
        PageResult<OperationLogVO> res = new PageResult<>();
        res.setPageNumber(query.getPageNumber());
        res.setPageSize(query.getPageSize());
        res.setTotal(page.getTotal());
        res.setElements(page.getRecords().stream().map(e -> {
            var row = converter.toVO(e, usernames.get(e.getOperatedBy()));
            row.setBusinessType(canonicalType(row.getBusinessType()));
            return row;
        }).toList());
        return res;
    }
}
