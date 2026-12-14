package com.inmaytide.orbit.core.module.file.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.inmaytide.orbit.core.module.file.domain.FileMeta;
import org.apache.ibatis.annotations.Mapper;

/** Persists file metadata independently of object storage. */
@Mapper
public interface FileMetaRepository extends BaseMapper<FileMeta> {
}
