package com.inmaytide.orbit.core.module.dictionary.service;

import com.inmaytide.orbit.core.module.dictionary.domain.CreateOrUpdateDictionaryCategoryRequest;
import com.inmaytide.orbit.core.module.dictionary.domain.DictionaryCategoryVO;
import com.inmaytide.orbit.framework.core.domain.dto.AffectedResult;

import java.util.List;

/**
 * @author inmaytide
 * @since 2026/11/6
 */
public interface DictionaryCategoryService {

    List<DictionaryCategoryVO> list();

    DictionaryCategoryVO getByCode(String code);

    DictionaryCategoryVO get(String id);

    DictionaryCategoryVO create(CreateOrUpdateDictionaryCategoryRequest request);

    DictionaryCategoryVO update(CreateOrUpdateDictionaryCategoryRequest request);

    AffectedResult delete(String id);

}
