package com.inmaytide.orbit.core.module.dictionary.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.inmaytide.orbit.core.constants.ErrorCode;
import com.inmaytide.orbit.core.module.dictionary.converter.DictionaryCategoryConverter;
import com.inmaytide.orbit.core.module.dictionary.domain.CreateOrUpdateDictionaryCategoryRequest;
import com.inmaytide.orbit.core.module.dictionary.domain.DictionaryCategory;
import com.inmaytide.orbit.core.module.dictionary.domain.DictionaryCategoryVO;
import com.inmaytide.orbit.core.module.dictionary.domain.DictionaryItem;
import com.inmaytide.orbit.core.module.dictionary.repository.DictionaryCategoryRepository;
import com.inmaytide.orbit.core.module.dictionary.repository.DictionaryItemRepository;
import com.inmaytide.orbit.core.module.dictionary.service.DictionaryCategoryService;
import com.inmaytide.orbit.core.module.dictionary.service.DictionaryItemService;
import com.inmaytide.orbit.framework.core.domain.dto.AffectedResult;
import com.inmaytide.orbit.framework.core.enums.EnableStatus;
import com.inmaytide.orbit.framework.core.exception.ProblemDetailsException;
import com.inmaytide.orbit.framework.security.SecurityUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

/**
 * @author inmaytide
 * @since 2026/11/6
 */
@Service
public class DictionaryCategoryServiceImpl implements DictionaryCategoryService {

    private final DictionaryCategoryRepository repository;

    private final DictionaryItemRepository itemRepository;

    private final DictionaryCategoryConverter converter;

    private final DictionaryItemService itemService;

    public DictionaryCategoryServiceImpl(DictionaryCategoryRepository repository, DictionaryItemRepository itemRepository, DictionaryCategoryConverter converter, DictionaryItemService itemService) {
        this.repository = repository;
        this.itemRepository = itemRepository;
        this.converter = converter;
        this.itemService = itemService;
    }

    @Override
    public List<DictionaryCategoryVO> list() {
        LambdaQueryWrapper<DictionaryCategory> wrapper = new LambdaQueryWrapper<>();
        wrapper.orderByAsc(DictionaryCategory::getDisplayOrder);
        if (!SecurityUtils.isSuperAdministrator()) {
            wrapper.eq(DictionaryCategory::getStatus, EnableStatus.ENABLED.getValue());
        }
        return repository.selectList(wrapper).stream().map(converter::toVO).toList();
    }

    @Override
    public DictionaryCategoryVO getByCode(String code) {
        List<DictionaryCategory> list = repository.selectList(new LambdaQueryWrapper<DictionaryCategory>().eq(DictionaryCategory::getCode, code));
        if (list.isEmpty()) {
            throw new ProblemDetailsException(ErrorCode.DICTIONARY_CATEGORY_NOT_FOUND, "未找到编码为[%s]的数据字典分类".formatted(code));
        }
        DictionaryCategoryVO res = converter.toVO(list.getFirst());
        res.setItems(itemService.getTree(list.getFirst()));
        return res;
    }

    @Override
    public DictionaryCategoryVO get(String id) {
        return converter.toVO(require(id));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DictionaryCategoryVO create(CreateOrUpdateDictionaryCategoryRequest request) {
        validateCode(request.getCode(), null);
        DictionaryCategory entity = converter.toEntity(request);
        entity.setId(null);
        entity.setCode(request.getCode().trim());
        entity.setName(request.getName().trim());
        entity.setParentId(normalizeParentId(request.getParentId()));
        applyDefaults(entity);
        validateParent(entity.getParentId(), null);
        repository.insert(entity);
        return converter.toVO(entity);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DictionaryCategoryVO update(CreateOrUpdateDictionaryCategoryRequest request) {
        DictionaryCategory entity = require(request.getId());
        validateCode(request.getCode(), entity.getId());
        entity.setCode(request.getCode().trim());
        entity.setName(request.getName().trim());
        entity.setDescription(request.getDescription());
        entity.setParentId(normalizeParentId(request.getParentId()));
        if (request.getDisplayOrder() != null) {
            entity.setDisplayOrder(request.getDisplayOrder());
        }
        if (request.getStatus() != null) {
            entity.setStatus(request.getStatus());
        }
        if (request.getMaxAllowedLevel() != null) {
            entity.setMaxAllowedLevel(request.getMaxAllowedLevel());
        }
        validateParent(entity.getParentId(), entity.getId());
        repository.updateById(entity);
        return converter.toVO(entity);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AffectedResult delete(String id) {
        require(id);
        long children = repository.selectCount(Wrappers.<DictionaryCategory>lambdaQuery()
                .eq(DictionaryCategory::getParentId, id));
        if (children > 0) {
            throw new ProblemDetailsException(ErrorCode.DICTIONARY_CATEGORY_HAS_CHILDREN, "请先删除子分类");
        }
        long items = itemRepository.selectCount(Wrappers.<DictionaryItem>lambdaQuery()
                .eq(DictionaryItem::getCategoryId, id));
        if (items > 0) {
            throw new ProblemDetailsException(ErrorCode.DICTIONARY_CATEGORY_IN_USE, "请先删除分类下的字典项");
        }
        repository.deleteById(id);
        return AffectedResult.of(1);
    }

    private DictionaryCategory require(String id) {
        DictionaryCategory entity = repository.selectById(id);
        if (entity == null) {
            throw new ProblemDetailsException(ErrorCode.DICTIONARY_CATEGORY_NOT_FOUND,
                    "未找到ID为[%s]的数据字典分类".formatted(id));
        }
        return entity;
    }

    private void applyDefaults(DictionaryCategory entity) {
        if (entity.getDisplayOrder() == null) {
            entity.setDisplayOrder(0);
        }
        if (entity.getStatus() == null) {
            entity.setStatus(EnableStatus.ENABLED.getValue());
        }
        if (entity.getMaxAllowedLevel() == null) {
            entity.setMaxAllowedLevel(-1);
        }
    }

    private void validateCode(String code, String excludeId) {
        LambdaQueryWrapper<DictionaryCategory> wrapper = Wrappers.<DictionaryCategory>lambdaQuery()
                .eq(DictionaryCategory::getCode, code.trim())
                .ne(StringUtils.isNotBlank(excludeId), DictionaryCategory::getId, excludeId);
        if (repository.selectCount(wrapper) > 0) {
            throw new ProblemDetailsException(ErrorCode.DICTIONARY_CATEGORY_CODE_DUPLICATED,
                    "数据字典分类编码[%s]已存在".formatted(code.trim()));
        }
    }

    private void validateParent(String parentId, String currentId) {
        if (StringUtils.isBlank(parentId)) {
            return;
        }
        DictionaryCategory parent = repository.selectById(parentId);
        if (parent == null) {
            throw new ProblemDetailsException(ErrorCode.DICTIONARY_CATEGORY_PARENT_INVALID, "父级分类不存在");
        }
        if (StringUtils.isNotBlank(currentId) && Objects.equals(parent.getId(), currentId)) {
            throw new ProblemDetailsException(ErrorCode.DICTIONARY_CATEGORY_PARENT_INVALID, "父级分类不能是自身");
        }
        String cursor = parent.getParentId();
        int guard = 0;
        while (StringUtils.isNotBlank(cursor) && guard++ < 100) {
            if (StringUtils.isNotBlank(currentId) && Objects.equals(cursor, currentId)) {
                throw new ProblemDetailsException(ErrorCode.DICTIONARY_CATEGORY_PARENT_INVALID, "父级分类不能是自身的子分类");
            }
            DictionaryCategory ancestor = repository.selectById(cursor);
            if (ancestor == null) {
                break;
            }
            cursor = ancestor.getParentId();
        }
    }

    private String normalizeParentId(String parentId) {
        return StringUtils.isBlank(parentId) ? null : parentId.trim();
    }

}
