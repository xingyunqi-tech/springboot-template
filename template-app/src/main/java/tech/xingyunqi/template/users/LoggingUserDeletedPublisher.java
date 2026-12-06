package tech.xingyunqi.template.users;

import java.net.URI;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.xingyunqi.template.platform.config.PlatformProperties;
import tools.jackson.databind.json.JsonMapper;

/** 默认实现：把 CloudEvents 事件写入日志。 */
class LoggingUserDeletedPublisher implements UserDeletedPublisher {

    private static final Logger LOG = LoggerFactory.getLogger(LoggingUserDeletedPublisher.class);

    private final JsonMapper json;
    private final URI source;
    private final Clock clock;

    LoggingUserDeletedPublisher(JsonMapper json, PlatformProperties platform, Clock clock) {
        this.json = json;
        this.source = URI.create("urn:service:" + platform.serviceName());
        this.clock = clock;
    }

    @Override
    public void publish(UUID userId) {
        LOG.info("{}", json.writeValueAsString(event(userId)));
    }

    Map<String, Object> event(UUID userId) {
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("specversion", "1.0");
        event.put("id", UUID.randomUUID().toString());
        event.put("source", source.toString());
        event.put("type", TYPE);
        event.put("time", clock.instant().toString());
        event.put("datacontenttype", "application/json");
        event.put("data", Map.of("userId", userId.toString()));
        return event;
    }
}
