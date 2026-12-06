package tech.xingyunqi.template.platform.testapp;

import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.hibernate.validator.constraints.CodePointLength;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;
import tech.xingyunqi.template.platform.idempotency.IdempotencyFilter;
import tech.xingyunqi.template.platform.idempotency.Idempotent;
import tech.xingyunqi.template.platform.ratelimit.RateLimit;
import tech.xingyunqi.template.platform.security.CurrentUser;
import tech.xingyunqi.template.platform.security.OptionalAuthentication;
import tech.xingyunqi.template.platform.security.RequireRecentLogin;
import tech.xingyunqi.template.platform.security.RequireVerifiedEmail;
import tech.xingyunqi.template.platform.web.PageQuery;

@RestController
@RequestMapping("/test")
public class TestController {

    public static final String TIGHT_RULE = "platform-test-tight";

    private final Map<String, AtomicInteger> calls = new ConcurrentHashMap<>();
    private final Map<String, CountDownLatch> entered = new ConcurrentHashMap<>();
    private final Map<String, CountDownLatch> releases = new ConcurrentHashMap<>();

    public record Item(@NotNull @Min(1) Integer qty) {}

    public record CreateRequest(
            @NotBlank @CodePointLength(max = 5) String name,
            @Nullable @Email String email,
            @NotNull @Size(min = 1, max = 2) List<@Valid Item> items,
            @Nullable LocalDate day,
            @Nullable Instant at) {}

    @PermitAll
    @GetMapping("/ping")
    public String ping() {
        return "pong";
    }

    @PermitAll
    @PostMapping("/echo")
    public Map<String, Object> echo(@RequestBody Map<String, Object> body) {
        return body;
    }

    @PermitAll
    @PostMapping("/validate")
    @ResponseStatus(HttpStatus.CREATED)
    public CreateRequest validate(@Valid @RequestBody CreateRequest request) {
        return request;
    }

    @PermitAll
    @GetMapping("/items/{id}")
    public Map<String, Object> item(@PathVariable int id, @RequestParam @Min(1) @Max(10) int size) {
        return Map.of("id", id, "size", size);
    }

    @PermitAll
    @GetMapping("/pages")
    public PageQuery pages(@Valid PageQuery query) {
        return query;
    }

    @PermitAll
    @OptionalAuthentication
    @GetMapping("/optional")
    public String optional(@RequestParam(defaultValue = "false") boolean require) {
        if (require) {
            return CurrentUser.require().id().toString();
        }
        return CurrentUser.optional().map(user -> user.id().toString()).orElse("anonymous");
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/me")
    public String me() {
        return CurrentUser.require().id().toString();
    }

    @PreAuthorize("hasAuthority('user:write')")
    @PostMapping("/admin")
    public void admin() {}

    @PreAuthorize("isAuthenticated()")
    @RequireRecentLogin
    @PostMapping("/recent")
    public void recent() {}

    @PreAuthorize("isAuthenticated()")
    @RequireVerifiedEmail
    @PostMapping("/verified")
    public void verified() {}

    @PermitAll
    @Idempotent
    @PostMapping("/idempotent")
    public Map<String, Object> idempotent(
            @RequestHeader(IdempotencyFilter.HEADER) String key, @RequestBody Map<String, Object> body) {
        return Map.of("count", call(key), "body", body);
    }

    @PermitAll
    @Idempotent
    @PostMapping("/idempotent/conflict")
    public Map<String, Object> idempotentConflict(@RequestHeader(IdempotencyFilter.HEADER) String key) {
        call(key);
        throw new AppException(ErrorCode.CONFLICT);
    }

    @PermitAll
    @Idempotent
    @PostMapping("/idempotent/failure")
    public Map<String, Object> idempotentFailure(@RequestHeader(IdempotencyFilter.HEADER) String key) {
        if (call(key) == 1) {
            throw new IllegalStateException("boom");
        }
        return Map.of("ok", true);
    }

    @PermitAll
    @Idempotent
    @PostMapping("/idempotent/slow")
    public Map<String, Object> idempotentSlow(@RequestHeader(IdempotencyFilter.HEADER) String key)
            throws InterruptedException {
        call(key);
        entered(key).countDown();
        if (!release(key).await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("not released");
        }
        return Map.of("ok", true);
    }

    @PermitAll
    @RateLimit(rule = TIGHT_RULE)
    @GetMapping("/limited")
    public String limited() {
        return "ok";
    }

    private int call(String key) {
        return calls.computeIfAbsent(key, ignored -> new AtomicInteger()).incrementAndGet();
    }

    public int calls(String key) {
        AtomicInteger count = calls.get(key);
        return count == null ? 0 : count.get();
    }

    public CountDownLatch entered(String key) {
        return entered.computeIfAbsent(key, ignored -> new CountDownLatch(1));
    }

    public CountDownLatch release(String key) {
        return releases.computeIfAbsent(key, ignored -> new CountDownLatch(1));
    }
}
