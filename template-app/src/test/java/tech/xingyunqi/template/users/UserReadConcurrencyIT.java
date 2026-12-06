package tech.xingyunqi.template.users;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
@TestPropertySource(
        properties = {
            "test.context=user-read-concurrency",
            "spring.datasource.hikari.maximum-pool-size=2",
            "spring.datasource.hikari.connection-timeout=10000"
        })
class UserReadConcurrencyIT {

    static final int CONCURRENCY = 24;

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JsonMapper json;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    UserService users;

    @Test
    void loadsUsersWithRolesConcurrentlyBeyondThePoolSize() throws Exception {
        Api api = new Api(mvc, json);
        Accounts.Account account = new Accounts(api, jdbc).register("read-concurrency");

        List<Boolean> found =
                concurrently(() -> users.findByEmail(account.email()).isPresent()
                        && users.findById(account.id()).isPresent());
        assertThat(found).containsOnly(true);

        List<Integer> statuses = concurrently(() -> new Api(mvc, json)
                .get("/api/v1/me", account.accessToken())
                .getResponse()
                .getStatus());
        assertThat(statuses).containsOnly(200);
    }

    private static <T> List<T> concurrently(Supplier<T> action) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < CONCURRENCY; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return action.get();
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get());
            }
            return results;
        }
    }
}
