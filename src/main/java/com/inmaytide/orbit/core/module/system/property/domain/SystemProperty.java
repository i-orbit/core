package com.inmaytide.orbit.core.module.system.property.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import com.inmaytide.orbit.framework.core.domain.TombstoneEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 系统属性配置
 *
 * @author inmaytide
 * @since 2026/12/1
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("system_property")
public class SystemProperty extends TombstoneEntity {

    /**
     * 租户ID, 0 表示全局默认值
     */
    private String tenantId;

    /**
     * 属性键
     */
    private String propertyKey;

    /**
     * 属性值
     */
    private String propertyValue;

    /**
     * 描述
     */
    private String description;

}
