package tech.xingyunqi.template.platform.idempotency;

import org.jspecify.annotations.Nullable;

/** {@code pending} 为首次请求处理中；{@code done} 时保存状态码、内容类型与响应体（base64）。 */
public record IdempotencyRecord(
        String state, String hash, int status, @Nullable String contentType, String body) {

    public static final String PENDING = "pending";
    public static final String DONE = "done";

    public static IdempotencyRecord pending(String hash) {
        return new IdempotencyRecord(PENDING, hash, 0, null, "");
    }

    public boolean isPending() {
        return PENDING.equals(state);
    }
}
