package com.inmaytide.orbit.core.module.task;

import com.inmaytide.orbit.framework.core.domain.dto.AffectedResult;
import com.inmaytide.orbit.framework.core.domain.dto.PageResult;
import com.inmaytide.orbit.framework.core.domain.dto.TaskEvent;
import com.inmaytide.orbit.framework.security.SecurityUtils;
import com.inmaytide.orbit.framework.clients.module.iam.api.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

@RestController
@RequestMapping("/api/tasks")
@RequiredArgsConstructor
public class TaskController {
    private final TaskService tasks;
    private final UserService users;

    /** Returns the authenticated user's assignments matching the requested page, status and filters. */
    @GetMapping
    public PageResult<TaskService.Card> list(@RequestParam(defaultValue = "1") int pageNumber,
                                            @RequestParam(defaultValue = "12") int pageSize,
                                            @RequestParam(defaultValue = "PENDING") TaskService.Status status,
                                            @RequestParam(required = false) TaskEvent.Priority priority,
                                            @RequestParam(required = false) String keyword,
                                            @RequestParam(required = false) String businessType,
                                            @RequestParam(required = false) Instant start,
                                            @RequestParam(required = false) Instant before) {
        return tasks.list(viewer(), pageNumber, pageSize, status, priority, keyword, start, before, businessType);
    }

    /** Returns the pending count across all dates for the current user. */
    @GetMapping("/pending-count")
    public long count() {
        return tasks.count(viewer());
    }

    /** Starts the specified pending assignment and returns the affected row count. */
    @PutMapping("/{id}/start")
    public AffectedResult start(@PathVariable String id) {
        return tasks.transition(viewer(), id, false);
    }

    /** Returns whether the authenticated user holds an active group claim on the given task. */
    @GetMapping("/{id}/claimed-by-me")
    public boolean ownsClaim(@PathVariable String id) {
        return tasks.ownsClaim(viewer(), id);
    }

    /** Releases the caller's claims for this task and returns the affected task count. */
    @PutMapping("/{id}/release")
    public AffectedResult release(@PathVariable String id) {
        return tasks.release(viewer(), id);
    }

    /** Completes the specified manual assignment and returns the affected row count. */
    @PutMapping("/{id}/complete")
    public AffectedResult complete(@PathVariable String id) {
        return tasks.transition(viewer(), id, true);
    }

    /** Resolves both access boundaries from the security context or rejects the request. */
    private TaskService.Viewer viewer() {
        return new TaskService.Viewer(
                SecurityUtils.getCurrentTenantId().filter(s -> !s.isBlank())
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN)),
                SecurityUtils.getCurrentAuthenticatedUserId().filter(s -> !s.isBlank())
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN)),
                users.currentGroupIds());
    }
}
