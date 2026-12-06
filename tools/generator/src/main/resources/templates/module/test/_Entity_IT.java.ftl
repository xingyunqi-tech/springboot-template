package tech.xingyunqi.template.${plural};

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.xingyunqi.template.platform.identity.UserDataCleaner;
import tech.xingyunqi.template.support.Accounts;
import tech.xingyunqi.template.support.Api;
import tech.xingyunqi.template.support.AppTest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@AppTest
class ${Entity}IT {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JsonMapper json;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ApplicationContext context;

    Api api;
    Accounts accounts;

    @BeforeEach
    void setUp() {
        api = new Api(mvc, json);
        accounts = new Accounts(api, jdbc);
    }

    @Test
    void createsReadsUpdatesAndDeletesOwn${Entity}() {
        String token = accounts.register("crud").accessToken();
        MvcTestResult created = api.post(
                "/api/v1/${plural}",
                Map.of("title", "Write docs", "description", "README", "dueDate", "2026-12-31"),
                token);
        assertThat(created).hasStatus(201);
        JsonNode ${name} = api.data(created);
        assertThat(${name}.path("status").asString()).isEqualTo("open");
        assertThat(${name}.path("dueDate").asString()).isEqualTo("2026-12-31");
        assertThat(${name}.path("version").asLong()).isZero();
        String path = "/api/v1/${plural}/" + ${name}.path("id").asString();

        assertThat(api.data(api.get(path, token)).path("title").asString()).isEqualTo("Write docs");

        JsonNode updated = api.data(api.put(path, update("Write docs", "done", 0), token));
        assertThat(updated.path("status").asString()).isEqualTo("done");
        assertThat(updated.path("version").asLong()).isEqualTo(1);
        assertThat(updated.path("description").isNull()).isTrue();

        MvcTestResult stale = api.put(path, update("Stale", "open", 0), token);
        assertThat(stale).hasStatus(409);
        assertThat(api.body(stale).path("errorKey").asString()).isEqualTo("common.conflict");

        assertThat(api.delete(path, token)).hasStatusOk();
        assertThat(api.get(path, token)).hasStatus(404);
    }

    @Test
    void validatesRequestBodies() {
        String token = accounts.register("invalid").accessToken();
        assertThat(error(api.post("/api/v1/${plural}", Map.of("title", " "), token)))
                .isEqualTo("title:required");
        assertThat(error(api.post("/api/v1/${plural}", Map.of("title", "x".repeat(201)), token)))
                .isEqualTo("title:maxLength");
        assertThat(error(api.post("/api/v1/${plural}", Map.of("title", "ok", "dueDate", "2026-13-01"), token)))
                .isEqualTo("dueDate:format");
        String id = api.data(api.post("/api/v1/${plural}", Map.of("title", "ok"), token))
                .path("id")
                .asString();
        assertThat(error(api.put("/api/v1/${plural}/" + id, update("ok", "archived", 0), token)))
                .isEqualTo("status:enum");
        assertThat(error(api.put("/api/v1/${plural}/" + id, Map.of("title", "ok", "status", 1, "version", 0), token)))
                .isEqualTo("status:enum");
        assertThat(error(api.put("/api/v1/${plural}/" + id, Map.of("title", "ok", "status", "open"), token)))
                .isEqualTo("version:required");
    }

    @Test
    void listsWithPaginationSortingAndStatusFilter() {
        String token = accounts.register("list").accessToken();
        for (String title : List.of("b", "a", "c")) {
            api.post("/api/v1/${plural}", Map.of("title", title), token);
        }
        JsonNode sorted = api.data(api.get("/api/v1/${plural}?sort=title", token));
        assertThat(titles(sorted)).containsExactly("a", "b", "c");
        assertThat(sorted.path("total").asLong()).isEqualTo(3);

        JsonNode second = api.data(api.get("/api/v1/${plural}?sort=-title&page=2&pageSize=2", token));
        assertThat(titles(second)).containsExactly("a");
        assertThat(second.path("page").asInt()).isEqualTo(2);

        JsonNode first = sorted.path("items").get(0);
        api.put("/api/v1/${plural}/" + first.path("id").asString(), update("a", "done", 0), token);
        assertThat(titles(api.data(api.get("/api/v1/${plural}?status=done", token))))
                .containsExactly("a");

        assertThat(error(api.get("/api/v1/${plural}?sort=owner", token))).isEqualTo("query.sort:enum");
        assertThat(error(api.get("/api/v1/${plural}?status=archived", token))).isEqualTo("query.status:enum");
    }

    @Test
    void scrollsOwn${Plural}WithCursor() {
        String token = accounts.register("scroll").accessToken();
        for (String title : List.of("1", "2", "3")) {
            api.post("/api/v1/${plural}", Map.of("title", title), token);
        }
        JsonNode first = api.data(api.get("/api/v1/${plural}/scroll?limit=2", token));
        assertThat(titles(first)).containsExactly("3", "2");
        String cursor = first.path("nextCursor").asString();
        JsonNode second = api.data(api.get("/api/v1/${plural}/scroll?limit=2&cursor=" + cursor, token));
        assertThat(titles(second)).containsExactly("1");
        assertThat(second.path("nextCursor").isNull()).isTrue();
        assertThat(error(api.get("/api/v1/${plural}/scroll?cursor=not-a-cursor", token)))
                .isEqualTo("query.cursor:format");
    }

    @Test
    void requiresPrivatePermissionsForOtherUsers${Plural}() {
        Accounts.Account owner = accounts.register("owner");
        String other = accounts.register("other").accessToken();
        String admin = accounts.admin("${name}-admin").accessToken();
        String id = api.data(api.post("/api/v1/${plural}", Map.of("title", "mine"), owner.accessToken()))
                .path("id")
                .asString();
        String path = "/api/v1/${plural}/" + id;

        assertThat(api.get(path, other)).hasStatus(404);
        assertThat(api.put(path, update("taken", "open", 0), other)).hasStatus(404);
        assertThat(api.delete(path, other)).hasStatus(404);
        assertThat(api.get("/api/v1/${plural}?ownerId=" + owner.id(), other)).hasStatus(403);

        assertThat(titles(api.data(api.get("/api/v1/${plural}?ownerId=" + owner.id(), admin))))
                .containsExactly("mine");
        assertThat(api.data(api.put(path, update("reviewed", "done", 0), admin))
                        .path("ownerId")
                        .asString())
                .isEqualTo(owner.id().toString());
        assertThat(api.delete(path, admin)).hasStatusOk();
    }

    @Test
    void replaysCreateWithSameIdempotencyKeyAndAuditsOnce() {
        Accounts.Account account = accounts.register("idem");
        String token = account.accessToken();
        String key = UUID.randomUUID().toString();
        String first = api.data(createWithKey(token, key)).path("id").asString();
        MvcTestResult replay = createWithKey(token, key);
        assertThat(replay).hasStatus(201);
        assertThat(api.data(replay).path("id").asString()).isEqualTo(first);
        assertThat(api.data(api.get("/api/v1/${plural}", token)).path("total").asLong())
                .isEqualTo(1);
        assertThat(jdbc.queryForList(
                        "SELECT resource_id FROM audit_logs WHERE action = '${name}.create' AND actor_id = ?",
                        String.class,
                        account.id()))
                .containsExactly(first);
    }

    @Test
    void auditsWritesAndRemoves${Plural}WithUserData() {
        Accounts.Account account = accounts.register("audited");
        String id = api.data(api.post("/api/v1/${plural}", Map.of("title", "audit me"), account.accessToken()))
                .path("id")
                .asString();
        assertThat(jdbc.queryForList(
                        "SELECT action FROM audit_logs WHERE resource_type = '${name}' AND resource_id = ?",
                        String.class,
                        id))
                .containsExactly("${name}.create");

        context.getBeansOfType(UserDataCleaner.class).values().forEach(cleaner -> cleaner.deleteUserData(account.id()));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ${plural} WHERE owner_id = ?", Long.class, account.id()))
                .isZero();
    }

    private MvcTestResult createWithKey(String token, String key) {
        return mvc.post()
                .uri("/api/v1/${plural}")
                .header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"once\"}")
                .exchange();
    }

    private static Map<String, Object> update(String title, String status, long version) {
        Map<String, Object> body = new HashMap<>();
        body.put("title", title);
        body.put("status", status);
        body.put("version", version);
        return body;
    }

    private String error(MvcTestResult result) {
        assertThat(result).hasStatus(422);
        JsonNode first = api.body(result).path("data").path("errors").get(0);
        return first.path("field").asString() + ":" + first.path("rule").asString();
    }

    private static List<String> titles(JsonNode page) {
        List<String> titles = new ArrayList<>();
        page.path("items").forEach(item -> titles.add(item.path("title").asString()));
        return titles;
    }
}
