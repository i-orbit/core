package com.inmaytide.orbit.core.module.operationlog.service.impl;

import com.inmaytide.orbit.core.module.operationlog.domain.OperationLog;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;

class OperationLogServiceImplTest {

    /** Checks legacy Kafka fields and stable codes without changing historical records. */
    @Test
    void acceptsLegacyReferences() {
        var mapper = new ObjectMapper();
        var log = mapper.readValue("""
                {"module":"iam","resourceType":"TenantOrder","resourceId":"order-1"}
                """, OperationLog.class);
        assertEquals("iam", log.getSource());
        assertEquals("order-1", log.getBusinessId());
        assertEquals("TENANT_ORDER", OperationLogServiceImpl.canonicalType(log.getBusinessType()));
        assertEquals("TenantOrder", log.getBusinessType());
        assertEquals("custom.Kind", OperationLogServiceImpl.canonicalType("custom.Kind"));
        assertNull(OperationLogServiceImpl.canonicalType(null));
    }
}
