package com.inmaytide.orbit.core.module.system.property.controller;

import com.inmaytide.orbit.core.CoreBusinessType;
import com.inmaytide.orbit.core.module.system.property.domain.SystemPropertyRequest;
import com.inmaytide.orbit.core.module.system.property.domain.SystemPropertyVO;
import com.inmaytide.orbit.core.module.system.property.service.SystemPropertyService;
import com.inmaytide.orbit.framework.core.domain.dto.AffectedResult;
import com.inmaytide.orbit.framework.log.OperationType;
import com.inmaytide.orbit.framework.log.annotation.OperationLog;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * @author inmaytide
 * @since 2026/12/1
 */
@RestController
@Tag(name = "系统属性配置")
@RequestMapping("/api/system/properties")
public class SystemPropertyController {

    private final SystemPropertyService service;

    public SystemPropertyController(SystemPropertyService service) {
        this.service = service;
    }

    /**
     * @param tenantId tenant whose configuration takes precedence
     * @param propertyKey system property key
     * @return the effective property value or HTTP 204 if unconfigured
     */
    @GetMapping(value = "/value", produces = "text/plain;charset=UTF-8")
    @PreAuthorize("hasRole('ROBOT')")
    public ResponseEntity<String> getValue(@RequestParam String tenantId, @RequestParam String propertyKey) {
        return service.getValue(tenantId, propertyKey)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping
    @Operation(summary = "查询指定租户的系统属性")
    @OperationLog(operationType = OperationType.QUERY, businessType = CoreBusinessType.Codes.SYSTEM_PROPERTY)
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','TENANT_ADMIN')")
    public List<SystemPropertyVO> list(@RequestParam(required = false) String tenantId) {
        return service.list(tenantId);
    }

    @PutMapping
    @Operation(summary = "新增或修改系统属性")
    @OperationLog(operationType = OperationType.UPDATE, businessType = CoreBusinessType.Codes.SYSTEM_PROPERTY)
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','TENANT_ADMIN')")
    public SystemPropertyVO save(@RequestBody @Validated SystemPropertyRequest request) {
        return service.save(request);
    }

    @DeleteMapping("{id}")
    @Operation(summary = "删除系统属性")
    @OperationLog(operationType = OperationType.DELETE, businessType = CoreBusinessType.Codes.SYSTEM_PROPERTY)
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','TENANT_ADMIN')")
    public AffectedResult delete(@PathVariable String id) {
        return service.delete(id);
    }

}
