package com.inmaytide.orbit.core.module.task;

import com.inmaytide.orbit.framework.core.domain.dto.AffectedResult;
import com.inmaytide.orbit.framework.core.domain.dto.PageResult;
import com.inmaytide.orbit.framework.core.domain.dto.TaskEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Collections;

@Service
@RequiredArgsConstructor
public class TaskService {
    private final JdbcTemplate db;

    record Viewer(String tenant, String user, List<String> groups) {}
    public enum Status { PENDING, IN_PROGRESS, COMPLETED, CANCELLED }
    public record Card(String id, String title, String description, String source, String businessType,
                       String businessId, String initiatorId, String priority, String completionMode,
                       String groupMode, boolean claimedByMe, boolean claimedByOther,
                       String status, String url, Instant createdAt, Instant dueAt) {}

    // A personal completion survives a later cancellation of the remaining assignments.
    private static final String STATUS = """
            CASE WHEN matched.open_targets=0 OR a.status='COMPLETED' THEN 'COMPLETED'
                 WHEN t.terminal_status IS NOT NULL THEN t.terminal_status
                 WHEN matched.available=0 THEN 'IN_PROGRESS'
                 ELSE COALESCE(a.status, 'PENDING') END
            """;

    /** Appends bound principals and returns a deduplicated visibility predicate for the viewer. */
    private String scope(Viewer viewer, List<Object> params) {
        params.add(viewer.user());
        params.add(viewer.user());
        params.add(viewer.tenant());
        params.add(viewer.user());
        String groups = "";
        if (!viewer.groups().isEmpty()) {
            groups = " OR (x.target_type='GROUP' AND x.target_id IN ("
                    + String.join(",", Collections.nCopies(viewer.groups().size(), "?")) + "))";
            params.addAll(viewer.groups());
        }
        params.add(viewer.user());
        return """
                FROM task t JOIN (
                    SELECT x.tenant_id, x.task_id,
                           MAX(CASE WHEN x.claimed_by=? THEN 1 ELSE 0 END) AS mine,
                           MAX(CASE WHEN x.completed_by IS NULL AND (x.claimed_by IS NULL OR x.claimed_by=?)
                                    THEN 1 ELSE 0 END) AS available,
                           MAX(CASE WHEN x.target_type='GROUP' THEN 1 ELSE 0 END) AS has_group,
                           MAX(CASE WHEN x.completed_by IS NULL THEN 1 ELSE 0 END) AS open_targets
                    FROM task_target x WHERE x.tenant_id=? AND ((x.target_type='USER' AND x.target_id=?)
                """ + groups + """
                    ) GROUP BY x.tenant_id, x.task_id
                ) matched ON matched.tenant_id=t.tenant_id AND matched.task_id=t.task_id
                LEFT JOIN task_assignee a ON t.tenant_id=a.tenant_id AND t.task_id=a.task_id AND a.user_id=?
                WHERE 1=1
                """;
    }

    /** Counts pending assignments belonging to the given tenant and user. */
    long count(Viewer viewer) {
        List<Object> params = new ArrayList<>();
        String query = "SELECT COUNT(*) " + scope(viewer, params) + " AND " + STATUS + "='PENDING'";
        return db.queryForObject(query, Long.class, params.toArray());
    }

    /** Returns one page of scoped assignments filtered by status, priority, text and creation interval. */
    @Transactional(readOnly = true)
    public PageResult<Card> list(Viewer viewer, int page, int size, Status status, TaskEvent.Priority priority,
                                 String keyword, Instant start, Instant before, String businessType) {
        if (page < 1 || size < 1 || size > 100 || keyword != null && keyword.length() > 128
                || start != null && before != null && !start.isBefore(before)) {
            throw new IllegalArgumentException("Invalid task filters");
        }
        List<Object> params = new ArrayList<>();
        String from = scope(viewer, params) + " AND " + STATUS + "=?";
        params.add(status.name());
        if (businessType != null && !businessType.isBlank()) {
            from += " AND t.business_type=?";
            params.add(businessType);
        }
        if (priority != null) {
            from += " AND t.priority=?";
            params.add(priority.name());
        }
        if (keyword != null && !keyword.isBlank()) {
            from += " AND (LOCATE(LOWER(?),LOWER(t.title))>0 OR LOCATE(LOWER(?),LOWER(t.description))>0)";
            params.add(keyword.strip());
            params.add(keyword.strip());
        }
        if (start != null) {
            from += " AND t.created_at>=?";
            params.add(Timestamp.from(start));
        }
        if (before != null) {
            from += " AND t.created_at<?";
            params.add(Timestamp.from(before));
        }
        Long total = db.queryForObject("SELECT COUNT(*) " + from, Long.class, params.toArray());
        params.add(size);
        params.add((long) (page - 1) * size);
        var cards = db.query("SELECT t.*, matched.has_group, matched.mine, matched.available, " + STATUS + " AS status " + from + """
                 ORDER BY CASE t.priority WHEN 'URGENT' THEN 1 WHEN 'HIGH' THEN 2 WHEN 'NORMAL' THEN 3 ELSE 4 END,
                    t.due_at IS NULL, t.due_at, t.created_at DESC, t.task_id LIMIT ? OFFSET ?
                """, (rs, row) -> {
            Timestamp due = rs.getTimestamp("due_at");
            return new Card(rs.getString("task_id"), rs.getString("title"), rs.getString("description"),
                    rs.getString("source"), rs.getString("business_type"), rs.getString("business_id"),
                    rs.getString("initiator_id"), rs.getString("priority"), rs.getString("completion_mode"),
                    rs.getBoolean("has_group") ? rs.getString("group_mode") : null,
                    rs.getBoolean("mine") && "IN_PROGRESS".equals(rs.getString("status")),
                    !rs.getBoolean("available") && "IN_PROGRESS".equals(rs.getString("status")),
                    rs.getString("status"), rs.getString("url"), rs.getTimestamp("created_at").toInstant(),
                    due == null ? null : due.toInstant());
        }, params.toArray());
        return new PageResult<>(page, size, total, cards);
    }

    /** Starts or completes only the viewer's eligible assignment, returning zero for stale or forbidden changes. */
    @Transactional
    public AffectedResult transition(Viewer viewer, String id, boolean complete) {
        return apply(viewer, id, complete, false);
    }

    /** Applies a producer-verified business completion for one member and their assigned groups. */
    @Transactional
    public void completeBusiness(Viewer viewer, String id) {
        apply(viewer, id, true, true);
    }

    /** Locks the task before inspecting membership, assignment progress or group claims. */
    private List<String> lock(Viewer viewer, String id) {
        return db.queryForList("""
                SELECT group_mode FROM task WHERE tenant_id=? AND task_id=? AND terminal_status IS NULL
                FOR UPDATE
                """, String.class, viewer.tenant(), id);
    }

    /** Returns whether the current member still owns a live claim in a matching group. */
    public boolean ownsClaim(Viewer viewer, String id) {
        List<Object> params = new ArrayList<>();
        String query = "SELECT COUNT(*) " + scope(viewer, params)
                + " AND matched.mine=1 AND t.terminal_status IS NULL AND t.task_id=?";
        params.add(id);
        return db.queryForObject(query, Long.class, params.toArray()) > 0;
    }

    /** Releases only this user's active claims and returns the number of tasks handed back. */
    @Transactional
    public AffectedResult release(Viewer viewer, String id) {
        if (lock(viewer, id).isEmpty()) {
            return AffectedResult.notAffected();
        }
        int released = db.update("""
                UPDATE task_target SET claimed_by=NULL WHERE tenant_id=? AND task_id=?
                AND target_type='GROUP' AND claimed_by=? AND completed_by IS NULL
                """, viewer.tenant(), id, viewer.user());
        if (released == 0) {
            return AffectedResult.notAffected();
        }
        db.update("DELETE FROM task_assignee WHERE tenant_id=? AND task_id=? AND user_id=? AND status='IN_PROGRESS'",
                viewer.tenant(), id, viewer.user());
        return AffectedResult.of(1);
    }

    /** Serializes competing members before reading shared progress and returns the winning change count. */
    private AffectedResult apply(Viewer viewer, String id, boolean complete, boolean business) {
        var modes = lock(viewer, id);
        if (modes.isEmpty()) {
            return AffectedResult.notAffected();
        }
        List<Object> params = new ArrayList<>();
        String query = "SELECT " + STATUS + scope(viewer, params) + " AND matched.available=1 AND t.task_id=?";
        params.add(id);
        if (complete) {
            query += " AND t.completion_mode=?";
            params.add(business ? "BUSINESS" : "MANUAL");
        }
        var states = db.queryForList(query, String.class, params.toArray());
        if (states.isEmpty() && business) {
            throw new IllegalArgumentException("Business completion does not match an assigned principal");
        }
        if (states.isEmpty() || !("PENDING".equals(states.getFirst())
                || complete && "IN_PROGRESS".equals(states.getFirst()))) {
            return AffectedResult.notAffected();
        }
        if ("ANY".equals(modes.getFirst()) && !viewer.groups().isEmpty()) {
            String assignment = complete ? "completed_by=?, claimed_by=NULL" : "claimed_by=?";
            db.batchUpdate("UPDATE task_target SET " + assignment + """
                     WHERE tenant_id=? AND task_id=? AND target_type='GROUP' AND target_id=?
                     AND completed_by IS NULL AND (claimed_by IS NULL OR claimed_by=?)
                    """, viewer.groups().stream().map(group ->
                    new Object[]{viewer.user(), viewer.tenant(), id, group, viewer.user()}).toList());
        }
        String next = complete ? "COMPLETED" : "IN_PROGRESS";
        db.update("""
                INSERT INTO task_assignee (tenant_id, task_id, user_id, status) VALUES (?,?,?,?)
                ON DUPLICATE KEY UPDATE status=?, updated_at=CURRENT_TIMESTAMP(6)
                """, viewer.tenant(), id, viewer.user(), next, next);
        return AffectedResult.of(1);
    }
}
