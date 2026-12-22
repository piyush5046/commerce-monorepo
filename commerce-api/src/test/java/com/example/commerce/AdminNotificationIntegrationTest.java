package com.example.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.commerce.entity.NotificationOutboxEntry;
import com.example.commerce.entity.NotificationOutboxStatus;
import com.example.commerce.entity.Role;
import com.example.commerce.entity.User;
import com.example.commerce.repository.NotificationOutboxRepository;
import com.example.commerce.repository.UserRepository;
import com.example.commerce.security.JwtService;
import com.example.commerce.service.AdminNotificationService;
import com.example.commerce.service.NotificationOutboxService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {
    "app.notifications.enabled=false",
    "spring.datasource.url=jdbc:h2:mem:admin_notification_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password="
})
@AutoConfigureMockMvc
@Transactional
class AdminNotificationIntegrationTest {
    @Autowired MockMvc mockMvc;
    @Autowired NotificationOutboxRepository outbox;
    @Autowired UserRepository users;
    @Autowired JwtService jwt;
    @Autowired NotificationOutboxService worker;
    @Autowired AdminNotificationService adminNotifications;
    String admin;
    String customer;
    NotificationOutboxEntry first;
    NotificationOutboxEntry second;
    NotificationOutboxEntry sent;

    @BeforeEach
    void setUp() {
        admin = token(Role.ADMIN);
        customer = token(Role.CUSTOMER);
        first = entry(NotificationOutboxStatus.FAILED, "2001-01-01T00:00:00Z");
        second = entry(NotificationOutboxStatus.FAILED, "2001-01-01T23:59:59Z");
        sent = entry(NotificationOutboxStatus.SENT, "2001-01-02T00:00:00Z");
    }

    @Test
    void protectsListAndRetryAndServesTheSpa() throws Exception {
        mockMvc.perform(get("/api/admin/notifications")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/notifications").header("Authorization", customer))
            .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/notifications/{id}/retry", first.getId())
                .header("Authorization", customer).contentType(MediaType.APPLICATION_JSON)
                .content("{\"retryGeneration\":0,\"confirmed\":true}"))
            .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/notifications")).andExpect(status().isOk())
            .andExpect(forwardedUrl("/index.html"));
    }

    @Test
    void filtersUtcDatesAndStatusesAndPaginatesWithoutExposingEmailBodies() throws Exception {
        String body = mockMvc.perform(get("/api/admin/notifications").header("Authorization", admin)
                .param("status", "FAILED").param("from", "2001-01-01").param("to", "2001-01-01")
                .param("size", "1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
            .andExpect(jsonPath("$.totalPages").value(2))
            .andExpect(jsonPath("$.items[0].id").value(second.getId()))
            .andExpect(jsonPath("$.items[0].attempts").value(5))
            .andExpect(jsonPath("$.items[0].retryGeneration").value(0))
            .andExpect(jsonPath("$.items[0].bodyText").doesNotExist())
            .andExpect(jsonPath("$.items[0].eventKey").doesNotExist())
            .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("private body", "private-event");
        mockMvc.perform(get("/api/admin/notifications").header("Authorization", admin)
                .param("status", "FAILED").param("from", "2001-01-01").param("to", "2001-01-01")
                .param("size", "1").param("page", "1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(first.getId()));
        for (String[] param : new String[][] {
            {"status", "WRONG"}, {"from", "2001-02-30"}, {"to", "0000-01-01"},
            {"page", "-1"}, {"page", "2147483647"}, {"size", "101"}, {"size", "not-a-number"}
        }) {
            mockMvc.perform(get("/api/admin/notifications").header("Authorization", admin)
                .param(param[0], param[1])).andExpect(status().isBadRequest());
        }
        mockMvc.perform(get("/api/admin/notifications").header("Authorization", admin)
                .param("from", "2001-01-02").param("to", "2001-01-01"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void retriesOnlyConfirmedCurrentFailuresAndRejectsStaleRequests() throws Exception {
        for (String content : new String[] {
            "{}", "{\"retryGeneration\":0,\"confirmed\":false}",
            "{\"retryGeneration\":-1,\"confirmed\":true}",
            "{\"retryGeneration\":0.5,\"confirmed\":true}",
            "{\"retryGeneration\":2147483648,\"confirmed\":true}"
        }) {
            retry(first.getId(), content, 400);
        }
        retry(sent.getId(), "{\"retryGeneration\":0,\"confirmed\":true}", 409);
        retry(Long.MAX_VALUE, "{\"retryGeneration\":0,\"confirmed\":true}", 404);
        retry(first.getId(), "{\"retryGeneration\":0,\"confirmed\":true}", 204);
        var queued = outbox.findById(first.getId()).orElseThrow();
        assertThat(queued.getStatus()).isEqualTo(NotificationOutboxStatus.PENDING);
        assertThat(queued.getAttempts()).isZero();
        assertThat(queued.getRetryGeneration()).isEqualTo(1);
        assertThat(queued.getLastError()).isEqualTo("MailSendException");
        retry(first.getId(), "{\"retryGeneration\":0,\"confirmed\":true}", 409);
        queued = outbox.findById(first.getId()).orElseThrow();
        queued.setStatus(NotificationOutboxStatus.FAILED);
        queued.setAttempts(5);
        outbox.saveAndFlush(queued);
        retry(first.getId(), "{\"retryGeneration\":0,\"confirmed\":true}", 409);
        retry(first.getId(), "{\"retryGeneration\":1,\"confirmed\":true}", 204);
        assertThat(outbox.findById(first.getId()).orElseThrow().getRetryGeneration()).isEqualTo(2);
    }

    @Test
    void expiredWorkersCannotOverwriteReclaimedOrManuallyRetriedNotifications() {
        NotificationOutboxEntry pending = entry(NotificationOutboxStatus.PENDING, "2001-01-03T00:00:00Z");
        pending.setAttempts(3);
        outbox.saveAndFlush(pending);
        Long id = pending.getId();
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS).plusSeconds(5);
        var oldClaim = worker.claim(id, now, now.plusSeconds(300)).orElseThrow();
        var lastClaim = worker.claim(id, now.plusSeconds(301), now.plusSeconds(601)).orElseThrow();
        assertThat(worker.markSent(oldClaim, now.plusSeconds(302))).isFalse();
        assertThat(worker.recordFailure(oldClaim, "OldFailure", now.plusSeconds(302))).isFalse();
        worker.failExpiredClaims(now.plusSeconds(602));
        assertThat(outbox.findById(id).orElseThrow().getStatus()).isEqualTo(NotificationOutboxStatus.FAILED);
        adminNotifications.retry(id, 0);
        var newClaim = worker.claim(id, now.plusSeconds(603), now.plusSeconds(903)).orElseThrow();
        assertThat(newClaim.getRetryGeneration()).isEqualTo(1);
        assertThat(worker.markSent(lastClaim, now.plusSeconds(604))).isFalse();
        assertThat(worker.recordFailure(lastClaim, "OldFailure", now.plusSeconds(604))).isFalse();
        assertThat(worker.markSent(newClaim, now.plusSeconds(605))).isTrue();
        assertThat(outbox.findById(id).orElseThrow().getStatus()).isEqualTo(NotificationOutboxStatus.SENT);
    }

    private void retry(long id, String content, int expectedStatus) throws Exception {
        mockMvc.perform(post("/api/admin/notifications/{id}/retry", id).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content(content))
            .andExpect(status().is(expectedStatus));
    }

    private NotificationOutboxEntry entry(NotificationOutboxStatus status, String created) {
        NotificationOutboxEntry entry = new NotificationOutboxEntry();
        entry.setEventKey("private-event-" + UUID.randomUUID());
        entry.setRecipientEmail("recipient@example.com");
        entry.setSubject("Test notification");
        entry.setBodyText("private body");
        entry.setStatus(status);
        entry.setAttempts(status == NotificationOutboxStatus.FAILED ? 5 : 1);
        entry.setLastError(status == NotificationOutboxStatus.FAILED ? "MailSendException" : null);
        ReflectionTestUtils.setField(entry, "createdAt", Instant.parse(created));
        return outbox.saveAndFlush(entry);
    }

    private String token(Role role) {
        User user = new User();
        user.setEmail("notification-admin-" + UUID.randomUUID() + "@example.com");
        user.setPasswordHash("unused");
        user.setRole(role);
        return "Bearer " + jwt.generateToken(users.saveAndFlush(user));
    }
}
