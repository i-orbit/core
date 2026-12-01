package com.inmaytide.orbit.core.module.system.property.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * @author inmaytide
 * @since 2026/12/1
 */
@Data
@Schema(name = "创建或修改系统属性请求")
public class SystemPropertyRequest {

    @Size(max = 32)
    @Schema(description = "租户ID, 0 表示全局默认值; 租户管理员可留空")
    private String tenantId;

    @NotBlank
    @Size(max = 128)
    @Schema(description = "属性键")
    private String propertyKey;

    @NotBlank
    @Size(max = 1024)
    @Schema(description = "属性值")
    private String propertyValue;

    @Size(max = 256)
    @Schema(description = "描述")
    private String description;

}
