package com.inmaytide.orbit.core.module.system.property.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.Instant;

/**
 * @author inmaytide
 * @since 2026/12/1
 */
@Data
@Schema(name = "系统属性配置")
public class SystemPropertyVO {

    @Schema(description = "主键标识")
    private String id;

    @Schema(description = "租户ID, 0 表示全局默认值")
    private String tenantId;

    @Schema(description = "属性键")
    private String propertyKey;

    @Schema(description = "属性值")
    private String propertyValue;

    @Schema(description = "描述")
    private String description;

    @Schema(description = "更新人")
    private String updatedBy;

    @Schema(description = "更新时间")
    private Instant updatedAt;

}
