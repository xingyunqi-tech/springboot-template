package tech.xingyunqi.template.support;

import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** 经接口注册与登录测试账号。 */
public final class Accounts {

    public static final String PASSWORD = "correct horse battery";

    /** 已登录的账号。 */
    public record Account(UUID id, String email, String accessToken, String refreshToken) {}

    private final Api api;
    private final JdbcTemplate jdbc;

    public Accounts(Api api, JdbcTemplate jdbc) {
        this.api = api;
        this.jdbc = jdbc;
    }

    public static String uniqueEmail(String name) {
        return UUID.randomUUID().toString().substring(0, 8) + "-" + name + "@example.com";
    }

    public Account register(String name) {
        String email = uniqueEmail(name);
        JsonNode data =
                api.data(api.post("/api/v1/auth/email/register", Map.of("email", email, "password", PASSWORD), null));
        return account(email, data);
    }

    public Account login(String email, String password) {
        JsonNode data =
                api.data(api.post("/api/v1/auth/email/login", Map.of("email", email, "password", password), null));
        return account(email, data);
    }

    /** 注册并授予 admin 后重新登录，使令牌带上 admin 角色。 */
    public Account admin(String name) {
        Account account = register(name);
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, 'admin')", account.id());
        return login(account.email(), PASSWORD);
    }

    private static Account account(String email, JsonNode data) {
        return new Account(
                UUID.fromString(data.path("user").path("id").asString()),
                email,
                data.path("accessToken").asString(),
                data.path("refreshToken").asString());
    }
}
