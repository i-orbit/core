package com.inmaytide.orbit.core.module.dictionary.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.inmaytide.orbit.core.constants.ErrorCode;
import com.inmaytide.orbit.core.module.dictionary.converter.DictionaryItemConverter;
import com.inmaytide.orbit.core.module.dictionary.domain.CreateOrUpdateDictionaryItemRequest;
import com.inmaytide.orbit.core.module.dictionary.domain.DictionaryCategory;
import com.inmaytide.orbit.core.module.dictionary.domain.DictionaryItem;
import com.inmaytide.orbit.core.module.dictionary.domain.DictionaryItemVO;
import com.inmaytide.orbit.core.module.dictionary.repository.DictionaryCategoryRepository;
import com.inmaytide.orbit.core.module.dictionary.repository.DictionaryItemRepository;
import com.inmaytide.orbit.core.module.dictionary.service.DictionaryItemService;
import com.inmaytide.orbit.framework.core.domain.dto.AffectedResult;
import com.inmaytide.orbit.framework.core.domain.dto.TreeNode;
import com.inmaytide.orbit.framework.core.enums.EnableStatus;
import com.inmaytide.orbit.framework.core.exception.ProblemDetailsException;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * @author inmaytide
 * @since 2026/11/11
 */
@Service
public class DictionaryItemServiceImpl implements DictionaryItemService {

    private final DictionaryItemRepository repository;

    private final DictionaryCategoryRepository categoryRepository;

    private final DictionaryItemConverter converter;

    public DictionaryItemServiceImpl(DictionaryItemRepository repository,
                                     DictionaryCategoryRepository categoryRepository,
                                     DictionaryItemConverter converter) {
        this.repository = repository;
        this.categoryRepository = categoryRepository;
        this.converter = converter;
    }

    private List<DictionaryItem> listByCategory(DictionaryCategory category) {
        LambdaQueryWrapper<DictionaryItem> wrapper = Wrappers.lambdaQuery();
        wrapper.eq(DictionaryItem::getCategoryId, Objects.requireNonNull(category).getId());
        wrapper.orderByAsc(DictionaryItem::getDisplayOrder);
        return repository.selectList(wrapper);
    }

    @Override
    public List<TreeNode<DictionaryItemVO>> getTree(DictionaryCategory category) {
        Objects.requireNonNull(category);
        List<DictionaryItemVO> items = listByCategory(category).stream().map(x -> converter.toVO(x, category.getCode())).toList();
        Map<String, TreeNode<DictionaryItemVO>> nodeMap = new HashMap<>(items.size());
        for (DictionaryItemVO item : items) {
            nodeMap.put(item.getId(), converter.toTreeNode(item, true));
        }
        List<TreeNode<DictionaryItemVO>> res = new ArrayList<>();
        for (DictionaryItemVO item : items) {
            String parentId = item.getParentId();
            if (StringUtils.isBlank(parentId)) {
                res.add(nodeMap.get(item.getId()));
                continue;
            }
            TreeNode<DictionaryItemVO> parent = nodeMap.get(parentId);
            if (parent != null) {
                parent.getChildren().add(nodeMap.get(item.getId()));
            } else {
                res.add(nodeMap.get(item.getId()));
            }
        }
        return res;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DictionaryItemVO create(CreateOrUpdateDictionaryItemRequest request) {
        DictionaryCategory category = requireCategory(request.getCategoryCode());
        validateCode(request.getCode(), null);
        DictionaryItem entity = converter.toEntity(request);
        entity.setId(null);
        entity.setCategoryId(category.getId());
        entity.setCode(request.getCode().trim());
        entity.setName(request.getName().trim());
        entity.setTenantId(StringUtils.trimToNull(request.getTenantId()));
        entity.setParentId(normalizeParentId(request.getParentId()));
        applyDefaults(entity);
        validateParent(category, entity, null);
        repository.insert(entity);
        return converter.toVO(entity, category.getCode());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DictionaryItemVO update(CreateOrUpdateDictionaryItemRequest request) {
        DictionaryItem entity = require(request.getId());
        DictionaryCategory category = requireCategory(request.getCategoryCode());
        if (!Objects.equals(entity.getCategoryId(), category.getId())) {
            throw new ProblemDetailsException(ErrorCode.DICTIONARY_ITEM_CATEGORY_IMMUTABLE,
                    "不允许修改字典项所属分类");
        }
        validateCode(request.getCode(), entity.getId());
        entity.setCode(request.getCode().trim());
        entity.setName(request.getName().trim());
        entity.setDescription(request.getDescription());
        entity.setTenantId(StringUtils.trimToNull(request.getTenantId()));
        entity.setParentId(normalizeParentId(request.getParentId()));
        if (request.getDisplayOrder() != null) {
            entity.setDisplayOrder(request.getDisplayOrder());
        }
        if (request.getStatus() != null) {
            entity.setStatus(request.getStatus());
        }
        validateParent(category, entity, entity.getId());
        repository.updateById(entity);
        return converter.toVO(entity, category.getCode());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AffectedResult delete(String id) {
        require(id);
        long children = repository.selectCount(Wrappers.<DictionaryItem>lambdaQuery()
                .eq(DictionaryItem::getParentId, id));
        if (children > 0) {
            throw new ProblemDetailsException(ErrorCode.DICTIONARY_ITEM_HAS_CHILDREN, "请先删除子字典项");
        }
        repository.deleteById(id);
        return AffectedResult.of(1);
    }

    @Override
    public Map<String, String> findNamesByIds(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyMap();
        }
        LambdaQueryWrapper<DictionaryItem> wrapper = new LambdaQueryWrapper<>();
        wrapper.select(DictionaryItem::getId, DictionaryItem::getName);
        return repository.selectList(wrapper)
                .stream()
                .collect(Collectors.toMap(DictionaryItem::getId, DictionaryItem::getName));
    }

    private DictionaryItem require(String id) {
        DictionaryItem entity = repository.selectById(id);
        if (entity == null) {
            throw new ProblemDetailsException(ErrorCode.DICTIONARY_ITEM_NOT_FOUND,
                    "未找到ID为[%s]的数据字典项".formatted(id));
        }
        return entity;
    }

    private DictionaryCategory requireCategory(String code) {
        DictionaryCategory category = categoryRepository.selectOne(Wrappers.<DictionaryCategory>lambdaQuery()
                .eq(DictionaryCategory::getCode, code));
        if (category == null) {
            throw new ProblemDetailsException(ErrorCode.DICTIONARY_CATEGORY_NOT_FOUND,
                    "未找到编码为[%s]的数据字典分类".formatted(code));
        }
        return category;
    }

    private void applyDefaults(DictionaryItem entity) {
        if (entity.getDisplayOrder() == null) {
            entity.setDisplayOrder(0);
        }
        if (entity.getStatus() == null) {
            entity.setStatus(EnableStatus.ENABLED.getValue());
        }
    }

    private void validateCode(String code, String excludeId) {
        LambdaQueryWrapper<DictionaryItem> wrapper = Wrappers.<DictionaryItem>lambdaQuery()
                .eq(DictionaryItem::getCode, code.trim())
                .ne(StringUtils.isNotBlank(excludeId), DictionaryItem::getId, excludeId);
        if (repository.selectCount(wrapper) > 0) {
            throw new ProblemDetailsException(ErrorCode.DICTIONARY_ITEM_CODE_DUPLICATED,
                    "数据字典项编码[%s]已存在".formatted(code.trim()));
        }
    }

    private void validateParent(DictionaryCategory category, DictionaryItem entity, String currentId) {
        if (StringUtils.isBlank(entity.getParentId())) {
            entity.setParentId(null);
            return;
        }
        DictionaryItem parent = repository.selectById(entity.getParentId());
        if (parent == null) {
            throw new ProblemDetailsException(ErrorCode.DICTIONARY_ITEM_PARENT_INVALID, "父级字典项不存在");
        }
        if (!Objects.equals(parent.getCategoryId(), category.getId())) {
            throw new ProblemDetailsException(ErrorCode.DICTIONARY_ITEM_PARENT_INVALID, "父级字典项不属于当前分类");
        }
        if (StringUtils.isNotBlank(currentId) && Objects.equals(parent.getId(), currentId)) {
            throw new ProblemDetailsException(ErrorCode.DICTIONARY_ITEM_PARENT_INVALID, "父级字典项不能是自身");
        }
        int level = 2;
        String cursor = parent.getParentId();
        int guard = 0;
        while (StringUtils.isNotBlank(cursor) && guard++ < 100) {
            if (StringUtils.isNotBlank(currentId) && Objects.equals(cursor, currentId)) {
                throw new ProblemDetailsException(ErrorCode.DICTIONARY_ITEM_PARENT_INVALID, "父级字典项不能是自身的子级");
            }
            DictionaryItem ancestor = repository.selectById(cursor);
            if (ancestor == null) {
                break;
            }
            level++;
            cursor = ancestor.getParentId();
        }
        Integer maxAllowedLevel = category.getMaxAllowedLevel();
        if (maxAllowedLevel != null && maxAllowedLevel >= 0 && level > maxAllowedLevel) {
            throw new ProblemDetailsException(ErrorCode.DICTIONARY_ITEM_LEVEL_EXCEEDED,
                    "超出字典分类允许的最大层级[%d]".formatted(maxAllowedLevel));
        }
    }

    private String normalizeParentId(String parentId) {
        return StringUtils.isBlank(parentId) ? null : parentId.trim();
    }

}
