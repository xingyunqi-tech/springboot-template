package tech.xingyunqi.template.jobs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tech.xingyunqi.template.auth.OneTimeTokens;
import tech.xingyunqi.template.sessions.SessionService;
import tech.xingyunqi.template.support.Accounts;
import tech.xingyunqi.template.support.Api;
import tech.xingyunqi.template.support.AppTest;
import tech.xingyunqi.template.users.UserPurgeDispatcher;
import tools.jackson.databind.json.JsonMapper;

@AppTest
class CleanupTasksIT {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JsonMapper json;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    SessionService sessions;

    @Autowired
    OneTimeTokens tokens;

    @Autowired
    UserPurgeDispatcher purges;

    @Test
    void deletesExpiredSessionsAndOneTimeTokens() {
        Accounts.Account account = new Accounts(new Api(mvc, json), jdbc).register("cleanup");
        jdbc.update("UPDATE sessions SET expires_at = now() - interval '1 minute' WHERE user_id = ?", account.id());
        jdbc.update(
                "INSERT INTO one_time_tokens (user_id, purpose, token_hash, expires_at)"
                        + " VALUES (?, 'verify_email', ?, now() - interval '1 minute')",
                account.id(),
                UUID.randomUUID().toString().getBytes());
        assertThat(sessions.deleteExpired()).isPositive();
        assertThat(tokens.deleteExpired()).isPositive();
        assertThat(count("SELECT count(*) FROM sessions WHERE user_id = ?", account.id()))
                .isZero();
        assertThat(count("SELECT count(*) FROM one_time_tokens WHERE user_id = ? AND expires_at < now()", account.id()))
                .isZero();
    }

    @Test
    void enqueuesOnePurgeJobPerPendingUser() {
        Accounts.Account account = new Accounts(new Api(mvc, json), jdbc).register("pending");
        jdbc.update("UPDATE users SET deleted_at = now() - interval '2 hours' WHERE id = ?", account.id());
        purges.enqueuePending();
        purges.enqueuePending();
        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> assertThat(count(
                                "SELECT count(*) FROM users WHERE id = ? AND purged_at IS NOT NULL", account.id()))
                        .isEqualTo(1));
        assertThat(count(
                        "SELECT count(*) FROM jobrunr_jobs WHERE jobSignature LIKE '%UserPurgeJob.purge%'"
                                + " AND jobAsJson LIKE ?",
                        "%" + account.id() + "%"))
                .isEqualTo(1);
    }

    private int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }
}
