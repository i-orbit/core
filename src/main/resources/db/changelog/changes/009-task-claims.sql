--liquibase formatted sql
--changeset orbit:009-task-claims
ALTER TABLE task_target ADD COLUMN claimed_by VARCHAR(64);
--rollback ALTER TABLE task_target DROP COLUMN claimed_by;
