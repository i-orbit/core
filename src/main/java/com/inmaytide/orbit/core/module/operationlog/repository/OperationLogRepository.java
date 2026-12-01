package com.inmaytide.orbit.core.module.operationlog.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.inmaytide.orbit.core.module.operationlog.domain.OperationLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * @author inmaytide
 * @since 2026/11/12
 */
@Mapper
public interface OperationLogRepository extends BaseMapper<OperationLog> {

    @Select("SELECT DISTINCT tenant_id FROM operation_log")
    List<String> selectDistinctTenantIds();

}
