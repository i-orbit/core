--liquibase formatted sql
--changeset orbit:010-file-reference-source
ALTER TABLE file_reference ADD COLUMN source VARCHAR(64);
--rollback ALTER TABLE file_reference DROP COLUMN source;

--changeset orbit:010-business-types
INSERT INTO dictionary_category (id, code, name, max_allowed_level)
VALUES ('70cc6a9cab4045aa9322a7d47c004682', 'BUSINESS_TYPE', '业务类型', 1);

INSERT INTO dictionary_item (id, category_id, code, name, display_order) VALUES
    ('3c687c4f1d1d47e1a8fd7c11a9ac798b', '70cc6a9cab4045aa9322a7d47c004682', 'USER', '用户', 0),
    ('ab7600377e8f4ddb81f478560cf00f88', '70cc6a9cab4045aa9322a7d47c004682', 'ROLE', '角色', 1),
    ('348382a492f94418b8ae9021d77e4641', '70cc6a9cab4045aa9322a7d47c004682', 'ORGANIZATION', '组织机构', 2),
    ('2ab42b8fdf7043dc850214c5b1a8a736', '70cc6a9cab4045aa9322a7d47c004682', 'POSITION', '岗位', 3),
    ('81fa2f5b37784494bf947c28701df26f', '70cc6a9cab4045aa9322a7d47c004682', 'TENANT', '租户', 4),
    ('05e1d7cbe8ef44f992899d37de122d90', '70cc6a9cab4045aa9322a7d47c004682', 'TENANT_ORDER', '租户订单', 5),
    ('a5ed8c60a1af46a5b0f050c87530e788', '70cc6a9cab4045aa9322a7d47c004682', 'USER_GROUP', '用户组', 6),
    ('ccefd0d053d449e3b332b87e64243369', '70cc6a9cab4045aa9322a7d47c004682', 'MENU', '菜单', 7),
    ('03dfcb32fb7548e09f84eda9214820ab', '70cc6a9cab4045aa9322a7d47c004682', 'STANDARD_MENU', '标准菜单', 8),
    ('d9417d247d5748feb8c3f080d4abeefe', '70cc6a9cab4045aa9322a7d47c004682', 'MODULE', '功能模块', 9),
    ('8b8b93b22939439ca76caa990f4898b5', '70cc6a9cab4045aa9322a7d47c004682', 'AREA', '行政区划', 10),
    ('0ba8996696d344efa2626666c56b61ae', '70cc6a9cab4045aa9322a7d47c004682', 'DICTIONARY', '数据字典', 11),
    ('c91f4987f68047568bba57bca98b69bb', '70cc6a9cab4045aa9322a7d47c004682', 'OPERATION_LOG', '操作日志', 12),
    ('5db3912349334bb58fbc6fd335bcc76e', '70cc6a9cab4045aa9322a7d47c004682', 'SYSTEM_PROPERTY', '系统属性', 13),
    ('6957206fc8c84ff289ac7d4971afb250', '70cc6a9cab4045aa9322a7d47c004682', 'MESSAGE', '消息', 14),
    ('e7cc94ea888e419fa6b40c97b1f74a86', '70cc6a9cab4045aa9322a7d47c004682', 'TASK', '任务', 15),
    ('8afc17ff4d3b4119a0a1ace8ecd8cf83', '70cc6a9cab4045aa9322a7d47c004682', 'FILE', '文件', 16);
--rollback DELETE FROM dictionary_item WHERE category_id = '70cc6a9cab4045aa9322a7d47c004682';
--rollback DELETE FROM dictionary_category WHERE id = '70cc6a9cab4045aa9322a7d47c004682';
