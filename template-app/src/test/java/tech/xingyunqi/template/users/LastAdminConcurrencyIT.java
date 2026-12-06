package tech.xingyunqi.template.users;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tech.xingyunqi.template.support.Accounts;
import tech.xingyunqi.template.support.Api;
import tech.xingyunqi.template.support.AppTest;
import tools.jackson.databind.json.JsonMapper;

@AppTest
@TestPropertySource(properties = "test.context=last-admin-concurrency")
class LastAdminConcurrencyIT {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JsonMapper json;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void allowsOnlyOneOfTwoAdminsToDisableTheOtherConcurrently() throws Exception {
        Api api = new Api(mvc, json);
        Accounts accounts = new Accounts(api, jdbc);
        Accounts.Account first = accounts.admin("race-first");
        Accounts.Account second = accounts.admin("race-second");
        List<Integer> statuses = race(() -> disable(first, second), () -> disable(second, first));
        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM users u JOIN user_roles r ON r.user_id = u.id AND r.role = 'admin'"
                                + " WHERE u.status = 'active' AND u.deleted_at IS NULL",
                        Integer.class))
                .isEqualTo(1);
    }

    private int disable(Accounts.Account actor, Accounts.Account target) {
        return new Api(mvc, json)
                .send("PATCH", "/api/v1/users/" + target.id(), Map.of("status", "disabled"), actor.accessToken())
                .getResponse()
                .getStatus();
    }

    private static List<Integer> race(Supplier<Integer> left, Supplier<Integer> right) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            CompletableFuture<Integer> a = CompletableFuture.supplyAsync(() -> await(start, left), executor);
            CompletableFuture<Integer> b = CompletableFuture.supplyAsync(() -> await(start, right), executor);
            start.countDown();
            return List.of(a.get(), b.get());
        }
    }

    private static int await(CountDownLatch start, Supplier<Integer> action) {
        try {
            start.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
        return action.get();
    }
}
