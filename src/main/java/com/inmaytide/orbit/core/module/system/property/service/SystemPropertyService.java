package com.inmaytide.orbit.core.module.system.property.service;

import com.inmaytide.orbit.core.module.system.property.domain.SystemPropertyRequest;
import com.inmaytide.orbit.core.module.system.property.domain.SystemPropertyVO;
import com.inmaytide.orbit.framework.core.domain.dto.AffectedResult;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * @author inmaytide
 * @since 2026/12/1
 */
public interface SystemPropertyService {

    String GLOBAL_TENANT_ID = "0";

    String RESOURCE_TYPE = "SystemProperty";

    /**
     * 查询指定租户的属性值, 租户未配置时回退到全局默认值
     */
    Optional<String> getValue(String tenantId, String propertyKey);

    /**
     * 查询指定属性键的全部租户配置, key 为租户ID
     */
    Map<String, String> findValuesByKey(String propertyKey);

    List<SystemPropertyVO> list(String tenantId);

    SystemPropertyVO save(SystemPropertyRequest request);

    AffectedResult delete(String id);

}
