package com.inmaytide.orbit.core.module.system.property.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.inmaytide.orbit.core.constants.ErrorCode;
import com.inmaytide.orbit.core.module.system.property.converter.SystemPropertyConverter;
import com.inmaytide.orbit.core.module.system.property.domain.SystemProperty;
import com.inmaytide.orbit.core.module.system.property.domain.SystemPropertyRequest;
import com.inmaytide.orbit.core.module.system.property.domain.SystemPropertyVO;
import com.inmaytide.orbit.core.module.system.property.repository.SystemPropertyRepository;
import com.inmaytide.orbit.core.module.system.property.service.SystemPropertyService;
import com.inmaytide.orbit.framework.core.constants.SystemPropertyKeys;
import com.inmaytide.orbit.framework.core.domain.dto.AffectedResult;
import com.inmaytide.orbit.framework.core.exception.ProblemDetailsException;
import com.inmaytide.orbit.framework.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * @author inmaytide
 * @since 2026/12/1
 */
@Service
@RequiredArgsConstructor
public class SystemPropertyServiceImpl implements SystemPropertyService {

    private final SystemPropertyRepository repository;

    private final SystemPropertyConverter converter;

    @Override
    public Optional<String> getValue(String tenantId, String propertyKey) {
        String key = normalizeKey(propertyKey);
        SystemProperty entity = find(tenantId, key);
        if (entity == null && !GLOBAL_TENANT_ID.equals(tenantId)) {
            entity = find(GLOBAL_TENANT_ID, key);
        }
        return Optional.ofNullable(entity).map(SystemProperty::getPropertyValue);
    }

    @Override
    public Map<String, String> findValuesByKey(String propertyKey) {
        String key = normalizeKey(propertyKey);
        return repository.selectList(Wrappers.<SystemProperty>lambdaQuery()
                        .eq(SystemProperty::getPropertyKey, key))
                .stream()
                .filter(entity -> entity.getTenantId() != null && entity.getPropertyValue() != null)
                .collect(Collectors.toMap(SystemProperty::getTenantId, SystemProperty::getPropertyValue,
                        (existing, replacement) -> replacement));
    }

    @Override
    public List<SystemPropertyVO> list(String tenantId) {
        String resolvedTenantId = resolveTenantId(tenantId);
        return repository.selectList(Wrappers.<SystemProperty>lambdaQuery()
                        .eq(SystemProperty::getTenantId, resolvedTenantId)
                        .orderByAsc(SystemProperty::getPropertyKey))
                .stream()
                .map(converter::toVO)
                .toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SystemPropertyVO save(SystemPropertyRequest request) {
        String tenantId = resolveTenantId(request.getTenantId());
        String key = normalizeKey(request.getPropertyKey());
        String value = StringUtils.trimToNull(request.getPropertyValue());
        if (value == null) {
            throw new ProblemDetailsException(ErrorCode.SYSTEM_PROPERTY_VALUE_INVALID, "系统属性值不能为空");
        }
        validateValue(key, value);
        SystemProperty entity = find(tenantId, key);
        if (entity == null) {
            entity = converter.toEntity(request);
            entity.setId(null);
            entity.setTenantId(tenantId);
            entity.setPropertyKey(key);
            entity.setPropertyValue(value);
            entity.setDescription(StringUtils.trimToNull(request.getDescription()));
            repository.insert(entity);
        } else {
            entity.setPropertyValue(value);
            entity.setDescription(StringUtils.trimToNull(request.getDescription()));
            repository.updateById(entity);
        }
        return converter.toVO(entity);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AffectedResult delete(String id) {
        SystemProperty entity = repository.selectById(id);
        if (entity == null) {
            throw new ProblemDetailsException(ErrorCode.SYSTEM_PROPERTY_NOT_FOUND, "未找到ID为[%s]的系统属性".formatted(id));
        }
        checkDeletable(entity);
        repository.deleteById(id);
        return AffectedResult.of(1);
    }

    private SystemProperty find(String tenantId, String propertyKey) {
        return repository.selectOne(Wrappers.<SystemProperty>lambdaQuery()
                .eq(SystemProperty::getTenantId, tenantId)
                .eq(SystemProperty::getPropertyKey, propertyKey));
    }

    private String normalizeKey(String propertyKey) {
        String key = StringUtils.trimToNull(propertyKey);
        if (key == null) {
            throw new ProblemDetailsException(ErrorCode.SYSTEM_PROPERTY_VALUE_INVALID, "系统属性键不能为空");
        }
        return key;
    }

    private void validateValue(String propertyKey, String propertyValue) {
        if (!Objects.equals(propertyKey, SystemPropertyKeys.OPERATION_LOG_RETENTION_DAYS)) {
            return;
        }
        try {
            int days = Integer.parseInt(propertyValue.trim());
            if (days <= 0) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException e) {
            throw new ProblemDetailsException(ErrorCode.SYSTEM_PROPERTY_VALUE_INVALID, "操作日志保留天数必须为正整数");
        }
    }

    private String resolveTenantId(String requestedTenantId) {
        if (SecurityUtils.isSuperAdministrator()) {
            return StringUtils.defaultIfBlank(requestedTenantId, GLOBAL_TENANT_ID);
        }
        String currentTenantId = SecurityUtils.getCurrentTenantId()
                .orElseThrow(() -> new ProblemDetailsException(ErrorCode.SYSTEM_PROPERTY_TENANT_FORBIDDEN, "当前用户没有可操作的租户"));
        if (StringUtils.isNotBlank(requestedTenantId) && !Objects.equals(requestedTenantId, currentTenantId)) {
            throw new ProblemDetailsException(ErrorCode.SYSTEM_PROPERTY_TENANT_FORBIDDEN, "无权操作指定租户的系统属性");
        }
        return currentTenantId;
    }

    private void checkDeletable(SystemProperty entity) {
        if (SecurityUtils.isSuperAdministrator()) {
            return;
        }
        String currentTenantId = SecurityUtils.getCurrentTenantId()
                .orElseThrow(() -> new ProblemDetailsException(ErrorCode.SYSTEM_PROPERTY_TENANT_FORBIDDEN, "当前用户没有可操作的租户"));
        if (GLOBAL_TENANT_ID.equals(entity.getTenantId()) || !Objects.equals(entity.getTenantId(), currentTenantId)) {
            throw new ProblemDetailsException(ErrorCode.SYSTEM_PROPERTY_TENANT_FORBIDDEN, "无权删除指定租户的系统属性");
        }
    }

}
