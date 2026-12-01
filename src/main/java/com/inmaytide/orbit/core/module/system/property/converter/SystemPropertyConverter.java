package com.inmaytide.orbit.core.module.system.property.converter;

import com.inmaytide.orbit.core.module.system.property.domain.SystemProperty;
import com.inmaytide.orbit.core.module.system.property.domain.SystemPropertyRequest;
import com.inmaytide.orbit.core.module.system.property.domain.SystemPropertyVO;
import org.mapstruct.Mapper;

/**
 * @author inmaytide
 * @since 2026/12/1
 */
@Mapper(componentModel = "spring")
public interface SystemPropertyConverter {

    SystemPropertyVO toVO(SystemProperty entity);

    SystemProperty toEntity(SystemPropertyRequest request);

}
