package tech.xingyunqi.template.users;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tech.xingyunqi.template.platform.config.PlatformProperties;
import tools.jackson.databind.json.JsonMapper;

class LoggingUserDeletedPublisherTest {

    @Test
    void buildsCloudEventWithUserIdData() {
        UUID userId = UUID.randomUUID();
        PlatformProperties platform =
                new PlatformProperties("test", "zh", "template-api", "1MiB", List.of(), "0", null, null, "prometheus");
        Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        Map<String, Object> event =
                new LoggingUserDeletedPublisher(JsonMapper.builder().build(), platform, clock).event(userId);
        assertThat(event)
                .containsEntry("specversion", "1.0")
                .containsEntry("type", "user.deleted")
                .containsEntry("source", "urn:service:template-api")
                .containsEntry("time", "2026-01-01T00:00:00Z")
                .containsEntry("datacontenttype", "application/json")
                .containsEntry("data", Map.of("userId", userId.toString()));
        assertThat(UUID.fromString((String) event.get("id"))).isNotNull();
    }
}
