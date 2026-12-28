package com.inmaytide.orbit.core.constants;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * core 服务业务错误码。
 *
 * @author inmaytide
 * @since 2026/11/26
 */
@Getter
@RequiredArgsConstructor
public enum ErrorCode implements com.inmaytide.orbit.framework.core.exception.ErrorCodeDescriptor {

    DICTIONARY_CATEGORY_NOT_FOUND(HttpStatus.NOT_FOUND, "dictionary_category_not_found", "未找到指定的数据字典分类"),
    DICTIONARY_CATEGORY_CODE_DUPLICATED(HttpStatus.BAD_REQUEST, "dictionary_category_code_duplicated", "数据字典分类编码已存在"),
    DICTIONARY_CATEGORY_PARENT_INVALID(HttpStatus.BAD_REQUEST, "dictionary_category_parent_invalid", "数据字典分类的父级不合法"),
    DICTIONARY_CATEGORY_HAS_CHILDREN(HttpStatus.BAD_REQUEST, "dictionary_category_has_children", "存在子分类，无法删除"),
    DICTIONARY_CATEGORY_IN_USE(HttpStatus.BAD_REQUEST, "dictionary_category_in_use", "分类下存在字典项，无法删除"),
    DICTIONARY_ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "dictionary_item_not_found", "未找到指定的数据字典项"),
    DICTIONARY_ITEM_CODE_DUPLICATED(HttpStatus.BAD_REQUEST, "dictionary_item_code_duplicated", "数据字典项编码已存在"),
    DICTIONARY_ITEM_PARENT_INVALID(HttpStatus.BAD_REQUEST, "dictionary_item_parent_invalid", "数据字典项的父级不合法"),
    DICTIONARY_ITEM_CATEGORY_IMMUTABLE(HttpStatus.BAD_REQUEST, "dictionary_item_category_immutable", "不允许修改字典项所属分类"),
    DICTIONARY_ITEM_LEVEL_EXCEEDED(HttpStatus.BAD_REQUEST, "dictionary_item_level_exceeded", "超出数据字典分类允许的最大层级"),
    DICTIONARY_ITEM_HAS_CHILDREN(HttpStatus.BAD_REQUEST, "dictionary_item_has_children", "存在子字典项，无法删除"),
    SYSTEM_PROPERTY_NOT_FOUND(HttpStatus.NOT_FOUND, "system_property_not_found", "未找到指定的系统属性"),
    SYSTEM_PROPERTY_TENANT_FORBIDDEN(HttpStatus.FORBIDDEN, "system_property_tenant_forbidden", "无权操作指定租户的系统属性"),
    SYSTEM_PROPERTY_VALUE_INVALID(HttpStatus.BAD_REQUEST, "system_property_value_invalid", "系统属性值不合法");

    private final HttpStatus httpStatus;

    private final String code;

    private final String description;

}
