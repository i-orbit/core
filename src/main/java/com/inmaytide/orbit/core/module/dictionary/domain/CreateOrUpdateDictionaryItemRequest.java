package com.inmaytide.orbit.core.module.dictionary.domain;

import com.inmaytide.orbit.framework.core.domain.ValidationGroups.Update;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.groups.Default;
import lombok.Data;

/**
 * @author inmaytide
 * @since 2026/11/30
 */
@Data
@Schema(name = "创建或修改数据字典项请求")
public class CreateOrUpdateDictionaryItemRequest {

    @NotBlank(groups = Update.class)
    @Schema(description = "主键标识")
    private String id;

    @NotBlank(groups = {Default.class, Update.class})
    @Schema(description = "所属分类编码")
    private String categoryCode;

    @Schema(description = "父级字典项ID")
    private String parentId;

    @NotBlank(groups = {Default.class, Update.class})
    @Schema(description = "字典项编码")
    private String code;

    @NotBlank(groups = {Default.class, Update.class})
    @Schema(description = "字典项名称")
    private String name;

    @Schema(description = "字典项说明")
    private String description;

    @Schema(description = "排序字段")
    private Integer displayOrder = 0;

    @Schema(description = "启用状态(1-启用;0-禁用;)")
    private Integer status = 1;

    @Schema(description = "所属租户ID, 为空表示系统通用")
    private String tenantId;

}
