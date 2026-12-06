package tech.xingyunqi.template.platform.idempotency;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.core.Ordered;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.util.WebUtils;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;
import tech.xingyunqi.template.platform.error.ValidationException;
import tech.xingyunqi.template.platform.ratelimit.ClientIps;
import tech.xingyunqi.template.platform.ratelimit.Subjects;
import tech.xingyunqi.template.platform.redis.RedisKeys;
import tech.xingyunqi.template.platform.security.CurrentUser;
import tech.xingyunqi.template.platform.web.RequestIds;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 约定 §6 {@code Idempotency-Key}：作用域 {@code {service}:idem:{主体}:{方法}:{路径}:{键}} 保存 24 小时；2xx / 4xx 保存后重放，5xx 释放该键；处理中
 * 409，请求体不同 422。注册顺序为 {@link #ORDER}，排在其他拦截器之后，只保存 handler 产生的响应。
 */
public final class IdempotencyInterceptor implements HandlerInterceptor {

    public static final Duration RETENTION = Duration.ofHours(24);
    public static final Duration IN_PROGRESS_TTL = Duration.ofMinutes(5);
    public static final int MAX_KEY_LENGTH = 255;
    public static final int ORDER = Ordered.LOWEST_PRECEDENCE;

    /** 重放响应时设置的请求属性，值为 {@link Boolean#TRUE}。 */
    public static final String REPLAYED = IdempotencyInterceptor.class.getName() + ".replayed";

    private static final String SCOPE = IdempotencyInterceptor.class.getName() + ".scope";
    private static final String REQUEST_ID = "requestId";

    private record Scope(String key, String hash) {}

    private final IdempotencyStore store;
    private final RedisKeys keys;
    private final ClientIps clientIps;
    private final JsonMapper json;

    public IdempotencyInterceptor(IdempotencyStore store, RedisKeys keys, ClientIps clientIps, JsonMapper json) {
        this.store = store;
        this.keys = keys;
        this.clientIps = clientIps;
        this.json = json;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        String key = request.getHeader(IdempotencyFilter.HEADER);
        if (key == null
                || !(handler instanceof HandlerMethod method)
                || !method.hasMethodAnnotation(Idempotent.class)) {
            return true;
        }
        if (key.isEmpty() || key.length() > MAX_KEY_LENGTH) {
            throw ValidationException.of(
                    "header." + IdempotencyFilter.HEADER,
                    key.isEmpty() ? "required" : "maxLength",
                    key.isEmpty() ? Map.of() : Map.of("max", MAX_KEY_LENGTH));
        }
        IdempotencyFilter.CapturingResponse capturing =
                WebUtils.getNativeResponse(response, IdempotencyFilter.CapturingResponse.class);
        if (capturing == null) {
            throw new IllegalStateException("IdempotencyFilter is not registered");
        }
        String subject = CurrentUser.optional()
                .map(user -> Subjects.user(user.id()))
                .orElseGet(() -> ClientIps.subject(clientIps.resolve(request)));
        Scope scope = new Scope(
                keys.key("idem:" + subject + ":" + request.getMethod() + ":" + request.getRequestURI() + ":" + key),
                hash(request));
        for (int attempt = 0; attempt < 2; attempt++) {
            Optional<IdempotencyRecord> existing = store.get(scope.key());
            if (existing.isPresent()) {
                replay(existing.get(), scope, request, response);
                return false;
            }
            if (store.begin(scope.key(), IdempotencyRecord.pending(scope.hash()), IN_PROGRESS_TTL)) {
                request.setAttribute(SCOPE, scope);
                capturing.capture();
                return true;
            }
        }
        throw new AppException(ErrorCode.IDEMPOTENCY_IN_PROGRESS);
    }

    private void replay(IdempotencyRecord record, Scope scope, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        if (!record.hash().equals(scope.hash())) {
            throw new AppException(ErrorCode.IDEMPOTENCY_KEY_MISMATCH);
        }
        if (record.isPending()) {
            throw new AppException(ErrorCode.IDEMPOTENCY_IN_PROGRESS);
        }
        request.setAttribute(REPLAYED, Boolean.TRUE);
        response.setStatus(record.status());
        if (record.contentType() != null) {
            response.setContentType(record.contentType());
        }
        byte[] body = Base64.getDecoder().decode(record.body());
        if (record.status() >= 400) {
            body = withRequestId(body, RequestIds.current(request));
        }
        response.getOutputStream().write(body);
    }

    byte[] withRequestId(byte[] body, String requestId) {
        try {
            if (json.readTree(body) instanceof ObjectNode node && node.has(REQUEST_ID)) {
                node.put(REQUEST_ID, requestId);
                return json.writeValueAsBytes(node);
            }
        } catch (JacksonException e) {
            return body;
        }
        return body;
    }

    @Override
    public void afterCompletion(
            HttpServletRequest request, HttpServletResponse response, Object handler, @Nullable Exception error) {
        if (!(request.getAttribute(SCOPE) instanceof Scope scope)) {
            return;
        }
        IdempotencyFilter.CapturingResponse cached =
                WebUtils.getNativeResponse(response, IdempotencyFilter.CapturingResponse.class);
        int status = response.getStatus();
        if (error != null || status >= 500 || cached == null) {
            store.release(scope.key());
            return;
        }
        store.complete(
                scope.key(),
                new IdempotencyRecord(
                        IdempotencyRecord.DONE,
                        scope.hash(),
                        status,
                        cached.getContentType(),
                        Base64.getEncoder().encodeToString(cached.captured())),
                RETENTION);
    }

    static String hash(HttpServletRequest request) throws IOException, ServletException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        if (IdempotencyFilter.isMultipart(request)) {
            for (Part part : request.getParts()) {
                field(digest, part.getName());
                field(digest, Objects.requireNonNullElse(part.getSubmittedFileName(), ""));
                field(digest, Objects.requireNonNullElse(part.getContentType(), ""));
                digest.update(
                        ByteBuffer.allocate(Long.BYTES).putLong(part.getSize()).array());
                try (InputStream input = part.getInputStream()) {
                    input.transferTo(new DigestOutputStream(OutputStream.nullOutputStream(), digest));
                }
            }
        } else {
            IdempotencyFilter.CachedBodyRequest cached =
                    WebUtils.getNativeRequest(request, IdempotencyFilter.CachedBodyRequest.class);
            digest.update(cached == null ? new byte[0] : cached.body());
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static void field(MessageDigest digest, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
        digest.update(bytes);
    }
}
