package tech.xingyunqi.template.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.slf4j.event.KeyValuePair;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.json.JsonMapper;

class JsonLogFormatterTest {

    private final JsonLogFormatter formatter = new JsonLogFormatter(
            new MockEnvironment().withProperty("app.service-name", "svc").withProperty("app.env", "production"));

    private Map<?, ?> format(LoggingEvent event) {
        String line = formatter.format(event);
        assertThat(line).endsWith("\n").doesNotContain("\n{");
        return JsonMapper.builder().build().readValue(line, Map.class);
    }

    private static LoggingEvent event(Level level, String message, @Nullable Throwable error) {
        LoggerContext context = new LoggerContext();
        LoggingEvent event = new LoggingEvent("test", context.getLogger("app.Test"), level, message, error, null);
        event.setMDCPropertyMap(Map.of());
        return event;
    }

    @Test
    void writesConventionFieldsAndMasksPersonalData() {
        LoggingEvent event = new LoggingEvent(
                "test",
                new LoggerContext().getLogger("app.Test"),
                Level.WARN,
                "user alice@example.com phone 13812345678",
                null,
                null);
        event.setMDCPropertyMap(Map.of("request_id", "req-1", "traceId", "t1", "spanId", "s1"));
        event.addKeyValuePair(new KeyValuePair("email", "bob@example.com"));
        event.addKeyValuePair(new KeyValuePair("count", 3));
        Map<?, ?> line = format(event);
        assertThat(line.get("level")).isEqualTo("warn");
        assertThat(line.get("service")).isEqualTo("svc");
        assertThat(line.get("env")).isEqualTo("production");
        assertThat(line.get("request_id")).isEqualTo("req-1");
        assertThat(line.get("trace_id")).isEqualTo("t1");
        assertThat(line.get("span_id")).isEqualTo("s1");
        assertThat((String) line.get("msg")).doesNotContain("alice@example.com", "13812345678");
        assertThat((String) line.get("email")).doesNotContain("bob@example.com");
        assertThat(line.get("count")).isEqualTo(3);
        assertThat((String) line.get("ts")).endsWith("Z");
    }

    @Test
    void includesMaskedStackTraceForErrors() {
        Map<?, ?> line = format(event(Level.ERROR, "failed", new IllegalStateException("for carol@example.com")));
        assertThat(line.get("level")).isEqualTo("error");
        assertThat((String) line.get("error")).contains("IllegalStateException").doesNotContain("carol@example.com");
    }

    @Test
    void mapsLevelsToLowerCaseNames() {
        assertThat(JsonLogFormatter.level(Level.INFO)).isEqualTo("info");
        assertThat(JsonLogFormatter.level(Level.DEBUG)).isEqualTo("debug");
        assertThat(JsonLogFormatter.level(Level.TRACE)).isEqualTo("debug");
    }
}
