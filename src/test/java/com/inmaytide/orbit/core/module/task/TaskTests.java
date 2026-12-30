package com.inmaytide.orbit.core.module.task;

import com.inmaytide.orbit.framework.core.domain.dto.TaskEvent;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TaskTests {
    private TaskService service;
    private TaskListener listener;
    private TransactionTemplate tx;
    private final TaskService.Viewer alice = new TaskService.Viewer("tenant", "alice", List.of("one", "two"));
    private final TaskService.Viewer bob = new TaskService.Viewer("tenant", "bob", List.of("two"));

    /** Installs the migration in an isolated MySQL-compatible database without MySQL collation options. */
    @BeforeEach
    void setup() throws IOException {
        var source = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        var db = new JdbcTemplate(source);
        var schema = new ClassPathResource("db/changelog/changes/007-tasks.sql").getContentAsString(StandardCharsets.UTF_8);
        db.execute(schema.replace(" DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin", ""));
        db.execute(new ClassPathResource("db/changelog/changes/008-task-group-mode.sql")
                .getContentAsString(StandardCharsets.UTF_8));
        db.execute(new ClassPathResource("db/changelog/changes/009-task-claims.sql")
                .getContentAsString(StandardCharsets.UTF_8));
        service = new TaskService(db);
        listener = new TaskListener(new ObjectMapper(), db, service);
        tx = new TransactionTemplate(new JdbcTransactionManager(source));
    }

    /** Sends a command with the given type, sequence and extra JSON fields in a transaction. */
    private void send(String type, int version, String fields) {
        String payload = """
                {"eventId":"e%d","taskId":"t","tenantId":"tenant","source":"iam","eventType":"%s","version":%d%s}
                """.formatted(version, type, version, fields);
        tx.executeWithoutResult(ignored -> listener.consume(new ConsumerRecord<>(TaskEvent.TOPIC, 0, 0, "t", payload)));
    }

    /** Creates a manual assignment for overlapping users and groups. */
    private void create() {
        send("CREATE", 1, """
                ,"businessType":"review","businessId":"1","completionMode":"MANUAL","title":"Review",
                "groupIds":["one","two"],"assigneeIds":["alice"]
                """);
    }

    /** Verifies deduplication, independent progress and immediate grant revocation. */
    @Test
    void groupScope() {
        create();
        create();
        assertEquals(1, service.count(alice));
        assertEquals(1, service.count(bob));
        var page = service.list(alice, 1, 12, TaskService.Status.PENDING, TaskEvent.Priority.NORMAL, "view", null, null, "review");
        assertEquals(1, page.getTotal());
        assertEquals("ALL", page.getElements().getFirst().groupMode());
        assertEquals(0, service.list(alice, 1, 12, TaskService.Status.PENDING, null, null, null, null, "TENANT").getTotal());
        assertEquals("Review", page.getElements().getFirst().title());
        var outsider = new TaskService.Viewer("tenant", "bob", List.of());
        var otherTenant = new TaskService.Viewer("other", "alice", List.of("one"));
        for (var user : List.of(outsider, otherTenant)) {
            assertEquals(0, service.count(user));
            assertEquals(0, service.transition(user, "t", true).getAffected());
        }
        assertEquals(1, service.transition(alice, "t", false).getAffected());
        assertEquals(1, service.transition(alice, "t", true).getAffected());
        assertEquals(0, service.transition(alice, "t", true).getAffected());
        assertEquals(1, service.count(bob));
        send("CANCEL", 2, "");
        assertEquals(0, service.count(bob));
        assertEquals(1, service.list(alice, 1, 12, TaskService.Status.COMPLETED, null, null, null, null, null).getTotal());
        assertEquals(1, service.list(bob, 1, 12, TaskService.Status.CANCELLED, null, null, null, null, null).getTotal());
    }

    /** Verifies ordered updates, group-only reassignment and business-controlled completion. */
    @Test
    void businessLifecycle() {
        send("CREATE", 1, """
                ,"businessType":"review","businessId":"1","title":"Review","groupIds":["one"],"url":"/review"
                """);
        assertEquals(0, service.transition(alice, "t", true).getAffected());
        assertEquals(0, service.count(bob));
        assertThrows(IllegalStateException.class, () -> send("COMPLETE", 3, ""));
        send("UPDATE", 2, ",\"title\":\"Next\",\"url\":\"/next\"");
        send("REASSIGN", 3, ",\"groupIds\":[\"two\"]");
        assertEquals(1, service.count(bob));
        assertEquals(0, service.count(new TaskService.Viewer("tenant", "alice", List.of("one"))));
        send("COMPLETE", 4, "");
        assertEquals(0, service.count(bob));
        assertEquals(0, service.transition(bob, "t", false).getAffected());
    }

    /** Ensures invalid targets and external redirects never create tasks or consume the event ID. */
    @Test
    void rejectsInvalidCommands() {
        String base = ",\"businessType\":\"review\",\"businessId\":\"1\",\"title\":\"Review\"";
        assertThrows(RuntimeException.class, () -> send("CREATE", 1, base));
        assertThrows(RuntimeException.class, () -> send("CREATE", 1,
                base + ",\"groupIds\":[\"one\"],\"url\":\"//example.org\""));
        assertEquals(0, service.count(alice));
        create();
        assertEquals(1, service.count(alice));
    }

    /** Ensures shared completion closes only matched groups, preserving direct and unrelated obligations. */
    @Test
    void anyMember() {
        send("CREATE", 1, """
                ,"businessType":"review","businessId":"1","completionMode":"MANUAL","title":"Review",
                "groupMode":"ANY","groupIds":["one","two"],"assigneeIds":["direct"]
                """);
        var peer = new TaskService.Viewer("tenant", "peer", List.of("two"));
        var direct = new TaskService.Viewer("tenant", "direct", List.of("two"));
        assertEquals(1, service.transition(peer, "t", false).getAffected());
        assertEquals(0, service.count(bob));
        assertEquals(0, service.transition(bob, "t", false).getAffected());
        assertEquals(0, service.transition(bob, "t", true).getAffected());
        assertEquals(0, service.release(bob, "t").getAffected());
        assertTrue(service.list(bob, 1, 12, TaskService.Status.IN_PROGRESS, null, null, null, null, null)
                .getElements().getFirst().claimedByOther());
        assertTrue(service.list(peer, 1, 12, TaskService.Status.IN_PROGRESS, null, null, null, null, null)
                .getElements().getFirst().claimedByMe());
        assertTrue(service.ownsClaim(peer, "t"));
        assertFalse(service.ownsClaim(bob, "t"));
        assertEquals(1, service.release(peer, "t").getAffected());
        assertFalse(service.ownsClaim(peer, "t"));
        assertEquals(1, service.count(bob));
        assertEquals(1, service.transition(bob, "t", false).getAffected());
        assertTrue(service.ownsClaim(bob, "t"));
        assertEquals(1, service.transition(bob, "t", true).getAffected());
        assertFalse(service.ownsClaim(bob, "t"));
        assertEquals(0, service.transition(peer, "t", true).getAffected());
        var history = service.list(peer, 1, 12, TaskService.Status.COMPLETED, null, null, null, null, null);
        assertEquals("ANY", history.getElements().getFirst().groupMode());
        assertEquals(1, service.count(alice));
        assertEquals(1, service.count(direct));
        assertEquals(1, service.transition(alice, "t", true).getAffected());
        assertEquals(0, service.count(new TaskService.Viewer("tenant", "new", List.of("one"))));
        send("REASSIGN", 2, ",\"groupIds\":[\"two\"]");
        assertEquals(1, service.count(bob));
    }

    /** Verifies that a business callback can close a single member or a shared group. */
    @Test
    void businessMemberCompletion() {
        send("CREATE", 1, """
                ,"businessType":"review","businessId":"1","title":"Review","groupIds":["two"],"url":"/review"
                """);
        String member = ",\"completedBy\":\"bob\",\"groupIds\":[\"two\"]";
        send("COMPLETE", 2, member);
        assertEquals(1, service.count(alice));
        assertEquals(0, service.count(bob));
        send("REASSIGN", 3, ",\"groupMode\":\"ANY\",\"groupIds\":[\"two\"]");
        send("COMPLETE", 4, member);
        assertEquals(0, service.count(alice));
    }

    /** Ensures two concurrent submissions for one shared group produce exactly one winner. */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void concurrentMembers(boolean complete) throws Exception {
        send("CREATE", 1, """
                ,"businessType":"review","businessId":"1","completionMode":"MANUAL","title":"Review",
                "groupMode":"ANY","groupIds":["two"]
                """);
        var gate = new java.util.concurrent.CyclicBarrier(2);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var results = List.of(alice, bob).stream().map(user -> pool.submit(() -> {
                gate.await(5, java.util.concurrent.TimeUnit.SECONDS);
                return tx.execute(ignored -> service.transition(user, "t", complete).getAffected());
            })).toList();
            assertEquals(1, results.getFirst().get() + results.getLast().get());
        }
    }
}
