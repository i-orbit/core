package com.inmaytide.orbit.core.module.dictionary.controller;

import com.inmaytide.orbit.core.CoreBusinessType;
import com.inmaytide.orbit.core.module.dictionary.domain.CreateOrUpdateDictionaryItemRequest;
import com.inmaytide.orbit.core.module.dictionary.domain.DictionaryItemVO;
import com.inmaytide.orbit.core.module.dictionary.service.DictionaryItemService;
import com.inmaytide.orbit.framework.core.domain.dto.AffectedResult;
import com.inmaytide.orbit.framework.core.domain.ValidationGroups.Update;
import com.inmaytide.orbit.framework.core.utils.MoreStrings;
import com.inmaytide.orbit.framework.log.OperationType;
import com.inmaytide.orbit.framework.log.annotation.OperationLog;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * @author inmaytide
 * @since 2026/11/30
 */
@RestController
@Tag(name = "数据字典项")
@RequestMapping("/api/dictionaries/items")
public class DictionaryItemController {

    private final DictionaryItemService service;

    public DictionaryItemController(DictionaryItemService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "创建数据字典项")
    @OperationLog(operationType = OperationType.CREATE, businessType = CoreBusinessType.Codes.DICTIONARY)
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public DictionaryItemVO create(@RequestBody @Validated CreateOrUpdateDictionaryItemRequest request) {
        return service.create(request);
    }

    @PutMapping
    @Operation(summary = "修改数据字典项")
    @OperationLog(operationType = OperationType.UPDATE, businessType = CoreBusinessType.Codes.DICTIONARY)
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public DictionaryItemVO update(@RequestBody @Validated(Update.class) CreateOrUpdateDictionaryItemRequest request) {
        return service.update(request);
    }

    @DeleteMapping("{id}")
    @Operation(summary = "删除数据字典项")
    @OperationLog(operationType = OperationType.DELETE, businessType = CoreBusinessType.Codes.DICTIONARY)
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public AffectedResult delete(@PathVariable String id) {
        return service.delete(id);
    }

    @GetMapping("names")
    @Operation(summary = "查询指定数据字典项显示名称")
    @OperationLog(operationType = OperationType.QUERY, businessType = CoreBusinessType.Codes.DICTIONARY)
    public Map<String, String> findNamesByIds(@RequestParam("ids") String ids) {
        return service.findNamesByIds(MoreStrings.splitByCommas(ids));
    }

}
