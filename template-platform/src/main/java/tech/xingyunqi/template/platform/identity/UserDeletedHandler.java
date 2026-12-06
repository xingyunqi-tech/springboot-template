package tech.xingyunqi.template.platform.identity;

import java.util.List;
import java.util.UUID;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 验证角色消费 {@code user.deleted}（约定 §10，CloudEvents 1.0 JSON，{@code data.userId}）：调用全部 {@link UserDataCleaner}。 */
public final class UserDeletedHandler {

    public static final String TYPE = "user.deleted";

    private final List<UserDataCleaner> cleaners;
    private final JsonMapper json;

    public UserDeletedHandler(List<UserDataCleaner> cleaners, JsonMapper json) {
        this.cleaners = List.copyOf(cleaners);
        this.json = json;
    }

    /** 处理一条事件；类型不是 {@code user.deleted} 时返回 false，事件无法解析时抛 {@link IllegalArgumentException}。 */
    public boolean handle(String event) {
        JsonNode root;
        try {
            root = json.readTree(event);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("user.deleted event is not valid JSON", e);
        }
        if (!TYPE.equals(root.path("type").asString(""))) {
            return false;
        }
        UUID userId;
        try {
            userId = UUID.fromString(root.path("data").path("userId").asString(""));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("user.deleted event has no valid data.userId", e);
        }
        handle(userId);
        return true;
    }

    public void handle(UUID userId) {
        for (UserDataCleaner cleaner : cleaners) {
            cleaner.deleteUserData(userId);
        }
    }
}
