package tech.xingyunqi.template.users;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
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
@TestPropertySource(properties = "test.context=last-admin")
class LastAdminIT {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JsonMapper json;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void keepsAtLeastOneActiveAdmin() {
        Api api = new Api(mvc, json);
        Accounts accounts = new Accounts(api, jdbc);
        Accounts.Account first = accounts.admin("first-admin");
        String self = "/api/v1/users/" + first.id();
        assertThat(api.send("PATCH", self, Map.of("status", "disabled"), first.accessToken()))
                .hasStatus(409)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("role.lastAdmin");
        assertThat(api.put(self + "/roles", Map.of("roles", List.of("user")), first.accessToken()))
                .hasStatus(409);
        assertThat(api.delete(self, first.accessToken())).hasStatus(409);
        assertThat(api.delete("/api/v1/me", first.accessToken())).hasStatus(409);

        Accounts.Account second = accounts.admin("second-admin");
        assertThat(api.send("PATCH", self, Map.of("status", "disabled"), second.accessToken()))
                .hasStatusOk();
        assertThat(api.delete("/api/v1/users/" + second.id(), second.accessToken()))
                .hasStatus(409);
        assertThat(api.send("PATCH", self, Map.of("status", "active"), second.accessToken()))
                .hasStatusOk();
        assertThat(api.delete("/api/v1/users/" + second.id(), second.accessToken()))
                .hasStatus(202);
    }
}
