--liquibase formatted sql
--changeset orbit:007-tasks
CREATE TABLE task (
    tenant_id VARCHAR(64) NOT NULL,
    task_id VARCHAR(64) NOT NULL,
    source VARCHAR(64) NOT NULL,
    business_type VARCHAR(128) NOT NULL,
    business_id VARCHAR(128) NOT NULL,
    initiator_id VARCHAR(64),
    title VARCHAR(255) NOT NULL,
    description TEXT,
    priority VARCHAR(16) NOT NULL,
    completion_mode VARCHAR(16) NOT NULL,
    url VARCHAR(2048),
    due_at DATETIME(6),
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    version BIGINT NOT NULL,
    terminal_status VARCHAR(16),
    PRIMARY KEY (tenant_id, task_id)
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE task_target (
    tenant_id VARCHAR(64) NOT NULL,
    task_id VARCHAR(64) NOT NULL,
    target_type VARCHAR(8) NOT NULL,
    target_id VARCHAR(64) NOT NULL,
    PRIMARY KEY (tenant_id, task_id, target_type, target_id),
    INDEX idx_task_target (tenant_id, target_type, target_id, task_id),
    CONSTRAINT fk_task_target FOREIGN KEY (tenant_id, task_id) REFERENCES task (tenant_id, task_id)
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE task_assignee (
    tenant_id VARCHAR(64) NOT NULL,
    task_id VARCHAR(64) NOT NULL,
    user_id VARCHAR(64) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (tenant_id, task_id, user_id),
    INDEX idx_my_tasks (tenant_id, user_id, status, task_id),
    CONSTRAINT fk_task_assignment FOREIGN KEY (tenant_id, task_id) REFERENCES task (tenant_id, task_id)
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE task_event (
    tenant_id VARCHAR(64) NOT NULL,
    event_id VARCHAR(64) NOT NULL,
    task_id VARCHAR(64) NOT NULL,
    event_type VARCHAR(16) NOT NULL,
    version BIGINT NOT NULL,
    received_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (tenant_id, event_id),
    UNIQUE KEY uk_task_version (tenant_id, task_id, version)
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
--rollback DROP TABLE task_event;
--rollback DROP TABLE task_assignee;
--rollback DROP TABLE task_target;
--rollback DROP TABLE task;
