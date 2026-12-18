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
@Schema(name = "创建或修改数据字典分类请求")
public class CreateOrUpdateDictionaryCategoryRequest {

    @NotBlank(groups = Update.class)
    @Schema(description = "主键标识")
    private String id;

    @Schema(description = "父级分类ID")
    private String parentId;

    @NotBlank(groups = {Default.class, Update.class})
    @Schema(description = "分类编码")
    private String code;

    @NotBlank(groups = {Default.class, Update.class})
    @Schema(description = "分类名称")
    private String name;

    @Schema(description = "分类描述")
    private String description;

    @Schema(description = "排序字段")
    private Integer displayOrder = 0;

    @Schema(description = "启用状态(1-启用;0-禁用;)")
    private Integer status = 1;

    @Schema(description = "字典项允许最大层级, -1表示不限制")
    private Integer maxAllowedLevel = -1;

}
