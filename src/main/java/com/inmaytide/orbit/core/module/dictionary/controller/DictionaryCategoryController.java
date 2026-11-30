package com.inmaytide.orbit.core.module.dictionary.controller;

import com.inmaytide.orbit.core.module.dictionary.domain.CreateOrUpdateDictionaryCategoryRequest;
import com.inmaytide.orbit.core.module.dictionary.domain.DictionaryCategoryVO;
import com.inmaytide.orbit.core.module.dictionary.service.DictionaryCategoryService;
import com.inmaytide.orbit.core.module.dictionary.service.DictionaryItemService;
import com.inmaytide.orbit.framework.core.domain.dto.AffectedResult;
import com.inmaytide.orbit.framework.core.domain.group.Update;
import com.inmaytide.orbit.framework.log.OperationType;
import com.inmaytide.orbit.framework.log.annotation.OperationLog;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * @author inmaytide
 * @since 2026/11/6
 */
@RestController
@Tag(name = "数据字典分类")
@RequestMapping("/api/dictionaries/categories")
public class DictionaryCategoryController {

    private final DictionaryCategoryService service;

    public DictionaryCategoryController(DictionaryCategoryService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "查询所有可用的数据字典分类", description = "超级管理员可返回禁用的数据字典分类")
    @OperationLog(operationType = OperationType.QUERY, resourceType = DictionaryItemService.RESOURCE_TYPE)
    public List<DictionaryCategoryVO> list() {
        return service.list();
    }

    @GetMapping("{code}")
    @Operation(summary = "查询指定数据字典分类(编码)详细信息")
    @OperationLog(operationType = OperationType.QUERY, resourceType = DictionaryItemService.RESOURCE_TYPE)
    public DictionaryCategoryVO getByCode(@PathVariable String code) {
        return service.getByCode(code);
    }

    @PostMapping
    @Operation(summary = "创建数据字典分类")
    @OperationLog(operationType = OperationType.CREATE, resourceType = DictionaryItemService.RESOURCE_TYPE)
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public DictionaryCategoryVO create(@RequestBody @Validated CreateOrUpdateDictionaryCategoryRequest request) {
        return service.create(request);
    }

    @PutMapping
    @Operation(summary = "修改数据字典分类")
    @OperationLog(operationType = OperationType.UPDATE, resourceType = DictionaryItemService.RESOURCE_TYPE)
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public DictionaryCategoryVO update(@RequestBody @Validated(Update.class) CreateOrUpdateDictionaryCategoryRequest request) {
        return service.update(request);
    }

    @DeleteMapping("{id}")
    @Operation(summary = "删除数据字典分类")
    @OperationLog(operationType = OperationType.DELETE, resourceType = DictionaryItemService.RESOURCE_TYPE)
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public AffectedResult delete(@PathVariable String id) {
        return service.delete(id);
    }

}
