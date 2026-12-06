package tech.xingyunqi.template.users;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.xingyunqi.template.support.Accounts;
import tech.xingyunqi.template.support.Api;
import tech.xingyunqi.template.support.AppTest;
import tech.xingyunqi.template.support.Images;
import tech.xingyunqi.template.verification.SmsCodes;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@AppTest
class UsersIT {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JsonMapper json;

    @Autowired
    JdbcTemplate jdbc;

    Api api;
    Accounts accounts;

    @BeforeEach
    void setUp() {
        api = new Api(mvc, json);
        accounts = new Accounts(api, jdbc);
    }

    @Test
    void returnsAndUpdatesCurrentUser() {
        Accounts.Account me = accounts.register("me");
        assertThat(api.data(api.get("/api/v1/me", me.accessToken()))
                        .path("email")
                        .asString())
                .isEqualTo(me.email());
        JsonNode updated = api.data(api.send("PATCH", "/api/v1/me", Map.of("displayName", "Neo"), me.accessToken()));
        assertThat(updated.path("displayName").asString()).isEqualTo("Neo");
        assertThat(api.get("/api/v1/me", null)).hasStatus(401);
    }

    @Test
    void changesPasswordAndRevokesOtherSessions() {
        Accounts.Account me = accounts.register("password");
        Accounts.Account other = accounts.login(me.email(), Accounts.PASSWORD);
        assertThat(api.put("/api/v1/me/password", Map.of("newPassword", "brand new pass"), me.accessToken()))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0].field")
                .isEqualTo("currentPassword");
        assertThat(api.put(
                        "/api/v1/me/password",
                        Map.of("currentPassword", "wrong password", "newPassword", "brand new pass"),
                        me.accessToken()))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("auth.passwordIncorrect");
        assertThat(api.put(
                        "/api/v1/me/password",
                        Map.of("currentPassword", Accounts.PASSWORD, "newPassword", "brand new pass"),
                        me.accessToken()))
                .hasStatusOk();
        assertThat(api.get("/api/v1/me", me.accessToken())).hasStatusOk();
        assertThat(api.get("/api/v1/me", other.accessToken())).hasStatus(401);
        assertThat(api.post(
                        "/api/v1/auth/email/login", Map.of("email", me.email(), "password", "brand new pass"), null))
                .hasStatusOk();
    }

    @Test
    void bindsPhoneWithSmsCode() {
        Accounts.Account me = accounts.register("phone");
        String phone = phone(me);
        assertThat(api.post("/api/v1/auth/sms/send", Map.of("phone", phone, "scene", "bind_phone"), me.accessToken()))
                .hasStatus(202);
        JsonNode bound = api.data(
                api.put("/api/v1/me/phone", Map.of("phone", phone, "code", SmsCodes.MOCK_CODE), me.accessToken()));
        assertThat(bound.path("phone").asString()).isEqualTo(phone);
    }

    @Test
    void rejectsPhoneOwnedByAnotherAccount() {
        Accounts.Account me = accounts.register("phone-taken");
        Accounts.Account owner = accounts.register("phone-owner");
        String phone = phone(me);
        jdbc.update("UPDATE users SET phone = ? WHERE id = ?", phone, owner.id());
        api.post("/api/v1/auth/sms/send", Map.of("phone", phone, "scene", "bind_phone"), me.accessToken());
        assertThat(api.put("/api/v1/me/phone", Map.of("phone", phone, "code", SmsCodes.MOCK_CODE), me.accessToken()))
                .hasStatus(409)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("user.phoneTaken");
    }

    @Test
    void rejectsWechatPhoneBindingWhenMiniAppIsDisabled() {
        Accounts.Account me = accounts.register("wechat-phone");
        assertThat(api.put("/api/v1/me/phone/wechat", Map.of("code", "x"), me.accessToken()))
                .hasStatus(404)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("auth.providerDisabled");
    }

    @Test
    void deletesAccountAndPurgesItsData() {
        Accounts.Account me = accounts.register("delete");
        String fileId = api.data(api.upload("avatar", "a.png", "image/png", Images.png(32), me.accessToken()))
                .path("id")
                .asString();
        assertThat(api.delete("/api/v1/me", me.accessToken())).hasStatus(202);
        assertThat(api.get("/api/v1/me", me.accessToken())).hasStatus(401);
        assertThat(api.post(
                        "/api/v1/auth/email/login", Map.of("email", me.email(), "password", Accounts.PASSWORD), null))
                .hasStatus(401);
        assertThat(api.post(
                        "/api/v1/auth/email/register",
                        Map.of("email", me.email(), "password", Accounts.PASSWORD),
                        null))
                .hasStatus(201);
        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> assertThat(jdbc.queryForObject(
                                "SELECT purged_at IS NOT NULL AND email IS NULL FROM users WHERE id = ?",
                                Boolean.class,
                                me.id()))
                        .isTrue());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM files WHERE id = ?::uuid", Integer.class, fileId))
                .isZero();
    }

    @Test
    void manageUsersRequiresPermissions() {
        Accounts.Account user = accounts.register("plain");
        assertThat(api.get("/api/v1/users", user.accessToken()))
                .hasStatus(403)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("common.forbidden");
        assertThat(api.get("/api/v1/roles", user.accessToken())).hasStatus(403);
    }

    @Test
    void createsListsAndFiltersUsers() {
        Accounts.Account admin = accounts.admin("admin-list");
        String email = Accounts.uniqueEmail("created");
        MvcTestResult created = api.post(
                "/api/v1/users",
                Map.of("email", email.toUpperCase(Locale.ROOT), "displayName", "Zed"),
                admin.accessToken());
        assertThat(created).hasStatus(201);
        JsonNode user = api.data(created);
        assertThat(user.path("email").asString()).isEqualTo(email);
        assertThat(user.path("hasPassword").asBoolean()).isFalse();
        assertThat(api.post("/api/v1/users", Map.of("email", email), admin.accessToken()))
                .hasStatus(409);
        assertThat(api.post("/api/v1/users", Map.of("displayName", "nobody"), admin.accessToken()))
                .hasStatus(422);
        assertThat(api.post("/api/v1/users", Map.of("email", " "), admin.accessToken()))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0].field")
                .isEqualTo("email");
        JsonNode page = api.data(api.get(
                "/api/v1/users?keyword=" + email.substring(0, 8) + "&status=active&role=user&pageSize=5",
                admin.accessToken()));
        assertThat(page.path("total").asLong()).isEqualTo(1);
        assertThat(page.path("pageSize").asInt()).isEqualTo(5);
        assertThat(page.path("items").get(0).path("id")).isEqualTo(user.path("id"));
        assertThat(api.get("/api/v1/users?sort=password", admin.accessToken()))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0].field")
                .isEqualTo("query.sort");
        assertThat(api.get("/api/v1/users?status=gone", admin.accessToken())).hasStatus(422);
        JsonNode sorted = api.data(api.get("/api/v1/users?sort=email&pageSize=100", admin.accessToken()));
        List<String> emails = sorted.path("items")
                .valueStream()
                .map(item -> item.path("email").asString())
                .filter(value -> !value.isEmpty())
                .toList();
        assertThat(emails).isSorted();
    }

    @Test
    void disablesUserAndRevokesSessions() {
        Accounts.Account admin = accounts.admin("admin-disable");
        Accounts.Account target = accounts.register("disabled");
        JsonNode updated = api.data(
                api.send("PATCH", "/api/v1/users/" + target.id(), Map.of("status", "disabled"), admin.accessToken()));
        assertThat(updated.path("status").asString()).isEqualTo("disabled");
        assertThat(api.get("/api/v1/me", target.accessToken())).hasStatus(401);
        assertThat(api.post(
                        "/api/v1/auth/email/login",
                        Map.of("email", target.email(), "password", Accounts.PASSWORD),
                        null))
                .hasStatus(403);
        assertThat(api.send("PATCH", "/api/v1/users/" + target.id(), Map.of("status", "gone"), admin.accessToken()))
                .hasStatus(422);
    }

    @Test
    void setsRolesRequiringUserRole() {
        Accounts.Account admin = accounts.admin("admin-roles");
        Accounts.Account target = accounts.register("promoted");
        assertThat(api.put(
                        "/api/v1/users/" + target.id() + "/roles",
                        Map.of("roles", List.of("admin")),
                        admin.accessToken()))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0].rule")
                .isEqualTo("contains");
        assertThat(api.put(
                        "/api/v1/users/" + target.id() + "/roles",
                        Map.of("roles", List.of("user", "root")),
                        admin.accessToken()))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0].rule")
                .isEqualTo("exists");
        JsonNode promoted = api.data(api.put(
                "/api/v1/users/" + target.id() + "/roles",
                Map.of("roles", List.of("user", "admin")),
                admin.accessToken()));
        assertThat(promoted.path("roles").toString()).isEqualTo("[\"admin\",\"user\"]");
        assertThat(api.get("/api/v1/me", target.accessToken())).hasStatus(401);
    }

    @Test
    void listsRolesAndPermissions() {
        Accounts.Account admin = accounts.admin("admin-rbac");
        JsonNode roles = api.data(api.get("/api/v1/roles", admin.accessToken()));
        assertThat(roles.findValuesAsString("code")).containsExactly("admin", "user");
        assertThat(roles.get(0).path("permissions").toString()).contains("user:read", "audit:read");
        assertThat(roles.get(0).path("name").asString()).isEqualTo("管理员");
        assertThat(api.data(api.get("/api/v1/permissions", admin.accessToken())).findValuesAsString("code"))
                .contains("user:read", "user:write", "role:read", "role:write", "audit:read");
    }

    @Test
    void recordsAuditLogsForAdministrativeChanges() {
        Accounts.Account admin = accounts.admin("admin-audit");
        Accounts.Account target = accounts.register("audited");
        api.send("PATCH", "/api/v1/users/" + target.id(), Map.of("displayName", "Audited"), admin.accessToken());
        api.send("PATCH", "/api/v1/users/" + target.id(), Map.of("displayName", "Again"), admin.accessToken());
        JsonNode first = api.data(api.get(
                "/api/v1/audit-logs?limit=1&actorId=" + admin.id() + "&action=user.update", admin.accessToken()));
        assertThat(first.path("items")).hasSize(1);
        JsonNode entry = first.path("items").get(0);
        assertThat(entry.path("resourceType").asString()).isEqualTo("user");
        assertThat(entry.path("resourceId").asString()).isEqualTo(target.id().toString());
        assertThat(entry.path("requestId").asString()).isNotBlank();
        String cursor = first.path("nextCursor").asString();
        assertThat(cursor).isNotBlank();
        JsonNode second = api.data(api.get(
                "/api/v1/audit-logs?limit=1&actorId=" + admin.id() + "&action=user.update&cursor=" + cursor,
                admin.accessToken()));
        assertThat(second.path("items")).hasSize(1);
        assertThat(second.path("nextCursor").isNull()).isTrue();
        assertThat(api.get("/api/v1/audit-logs", target.accessToken())).hasStatus(403);
    }

    private static String phone(Accounts.Account account) {
        return "+86137" + String.format("%08d", Math.floorMod(account.id().getLeastSignificantBits(), 100_000_000L));
    }
}
