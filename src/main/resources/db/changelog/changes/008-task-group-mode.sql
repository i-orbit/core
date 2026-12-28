--liquibase formatted sql
--changeset orbit:008-task-group-mode
ALTER TABLE task ADD COLUMN group_mode VARCHAR(8) NOT NULL DEFAULT 'ALL';
ALTER TABLE task_target ADD COLUMN completed_by VARCHAR(64);
--rollback ALTER TABLE task_target DROP COLUMN completed_by;
--rollback ALTER TABLE task DROP COLUMN group_mode;
