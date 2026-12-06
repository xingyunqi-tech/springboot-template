package tech.xingyunqi.template.platform.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class UserDeletedHandlerTest {

    private final List<String> calls = new ArrayList<>();
    private final UserDeletedHandler handler = new UserDeletedHandler(
            List.of(id -> calls.add("files:" + id), id -> calls.add("todos:" + id)),
            JsonMapper.builder().build());

    @Test
    void callsEveryCleanerForUserDeletedEvent() {
        UUID userId = UUID.randomUUID();
        boolean handled = handler.handle("{\"specversion\":\"1.0\",\"id\":\"e1\",\"source\":\"urn:service:auth\","
                + "\"type\":\"user.deleted\",\"data\":{\"userId\":\"" + userId + "\"}}");
        assertThat(handled).isTrue();
        assertThat(calls).containsExactly("files:" + userId, "todos:" + userId);
    }

    @Test
    void ignoresOtherEventTypes() {
        assertThat(handler.handle("{\"type\":\"user.created\",\"data\":{\"userId\":\"" + UUID.randomUUID() + "\"}}"))
                .isFalse();
        assertThat(calls).isEmpty();
    }

    @Test
    void propagatesCleanerFailuresUnchanged() {
        IllegalArgumentException failure = new IllegalArgumentException("storage rejected key");
        UserDeletedHandler failing = new UserDeletedHandler(
                List.of(id -> {
                    throw failure;
                }),
                JsonMapper.builder().build());
        assertThatThrownBy(() -> failing.handle(
                        "{\"type\":\"user.deleted\",\"data\":{\"userId\":\"" + UUID.randomUUID() + "\"}}"))
                .isSameAs(failure);
    }

    @Test
    void rejectsMalformedEvents() {
        assertThatThrownBy(() -> handler.handle("not json")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> handler.handle("{\"type\":\"user.deleted\",\"data\":{}}"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> handler.handle("{\"type\":\"user.deleted\",\"data\":{\"userId\":\"x\"}}"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(calls).isEmpty();
    }
}
