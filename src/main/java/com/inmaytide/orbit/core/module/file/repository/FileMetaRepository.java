package com.inmaytide.orbit.core.module.file.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.inmaytide.orbit.core.module.file.domain.FileMeta;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/** Persists file metadata independently of object storage. */
@Mapper
public interface FileMetaRepository extends BaseMapper<FileMeta> {

    /**
     * Locks the file metadata for archival.
     *
     * @param id file identifier
     * @return locked metadata, or null when absent
     */
    @Select("SELECT * FROM file_meta WHERE id = #{id} FOR UPDATE")
    FileMeta lockById(String id);
}
