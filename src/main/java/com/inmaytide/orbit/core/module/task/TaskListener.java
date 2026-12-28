package com.inmaytide.orbit.core.module.task;

import com.inmaytide.orbit.framework.core.domain.dto.TaskEvent;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.sql.Timestamp;
import java.util.ArrayList;

@Component
@RequiredArgsConstructor
public class TaskListener {
    private final ObjectMapper mapper;
    private final JdbcTemplate db;
    private final TaskService tasks;

    /** Applies a keyed JSON command and its receipt in one transaction before offset acknowledgment. */
    @KafkaListener(topics = TaskEvent.TOPIC, groupId = "core-tasks", containerFactory = "taskKafkaFactory",
            properties = "auto.offset.reset=earliest")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void consume(ConsumerRecord<String, String> record) {
        TaskEvent e = mapper.readValue(record.value(), TaskEvent.class);
        if (e == null || !e.taskId().equals(record.key())) {
            throw new IllegalArgumentException("Expected task ID as Kafka key");
        }
        String tenant = e.tenantId();
        String id = e.taskId();
        if (db.queryForObject("SELECT COUNT(*) FROM task_event WHERE tenant_id=? AND event_id=?",
                Long.class, tenant, e.eventId()) != 0) {
            return;
        }
        Timestamp due = e.dueAt() == null ? null : Timestamp.from(e.dueAt());
        if (e.eventType() == TaskEvent.Type.CREATE) {
            db.update("""
                    INSERT INTO task (tenant_id, task_id, source, business_type, business_id, initiator_id,
                        title, description, priority, completion_mode, url, due_at, group_mode, version)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,1)
                    """, tenant, id, e.source(), e.businessType(), e.businessId(), e.initiatorId(),
                    e.title(), e.description(), e.priority().name(), e.completionMode().name(), e.url(), due, e.groupMode().name());
            assign(e);
        } else {
            var task = db.queryForMap("""
                    SELECT version, completion_mode FROM task
                    WHERE tenant_id=? AND task_id=? AND source=? AND terminal_status IS NULL FOR UPDATE
                    """, tenant, id, e.source());
            long previous = ((Number) task.get("version")).longValue();
            if (previous >= e.version()) {
                return;
            }
            if (previous + 1 != e.version()) {
                throw new IllegalStateException("Missing task version or task already closed");
            }
            switch (e.eventType()) {
                case UPDATE -> {
                    if ("BUSINESS".equals(task.get("completion_mode")) && e.url() == null) {
                        throw new IllegalArgumentException("Business tasks require a path");
                    }
                    db.update("""
                            UPDATE task SET title=?, description=?, priority=?, url=?, due_at=?
                            WHERE tenant_id=? AND task_id=?
                            """, e.title(), e.description(), e.priority().name(), e.url(), due, tenant, id);
                }
                case REASSIGN -> {
                    if (e.groupMode() != null) {
                        db.update("UPDATE task SET group_mode=? WHERE tenant_id=? AND task_id=?",
                                e.groupMode().name(), tenant, id);
                    }
                    db.update("DELETE FROM task_assignee WHERE tenant_id=? AND task_id=?", tenant, id);
                    db.update("DELETE FROM task_target WHERE tenant_id=? AND task_id=?", tenant, id);
                    assign(e);
                }
                case COMPLETE, CANCEL -> {
                    if (e.completedBy() != null) {
                        tasks.completeBusiness(new TaskService.Viewer(tenant, e.completedBy(), e.groupIds()), id);
                    } else {
                        db.update("UPDATE task SET terminal_status=? WHERE tenant_id=? AND task_id=?",
                                e.eventType() == TaskEvent.Type.COMPLETE ? "COMPLETED" : "CANCELLED", tenant, id);
                    }
                }
                default -> throw new IllegalArgumentException("Unexpected task command");
            }
            db.update("UPDATE task SET version=? WHERE tenant_id=? AND task_id=?", e.version(), tenant, id);
        }
        db.update("""
                INSERT INTO task_event (tenant_id, event_id, task_id, event_type, version) VALUES (?,?,?,?,?)
                """, tenant, e.eventId(), id, e.eventType().name(), e.version());
    }

    /** Stores principals instead of freezing membership when the event arrives. */
    private void assign(TaskEvent e) {
        var targets = new ArrayList<Object[]>();
        e.assigneeIds().forEach(id -> targets.add(new Object[]{e.tenantId(), e.taskId(), "USER", id}));
        e.groupIds().forEach(id -> targets.add(new Object[]{e.tenantId(), e.taskId(), "GROUP", id}));
        db.batchUpdate("INSERT INTO task_target (tenant_id, task_id, target_type, target_id) VALUES (?,?,?,?)", targets);
    }
}
