package com.inmaytide.orbit.core.module.system.property.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.inmaytide.orbit.core.module.system.property.domain.SystemProperty;
import org.apache.ibatis.annotations.Mapper;

/**
 * @author inmaytide
 * @since 2026/12/1
 */
@Mapper
public interface SystemPropertyRepository extends BaseMapper<SystemProperty> {
}
