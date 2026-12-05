package tech.xingyunqi.template.platform.observability;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.event.KeyValuePair;
import org.springframework.boot.logging.structured.StructuredLogFormatter;
import org.springframework.core.env.Environment;
import tech.xingyunqi.template.platform.json.Instants;
import tools.jackson.databind.json.JsonMapper;

/**
 * 约定 §8 JSON 行日志：{@code ts}、{@code level}、{@code msg}、{@code service}、{@code env}、{@code request_id}、{@code trace_id}、
 * {@code span_id}，以及事件上的键值对；消息中的邮箱与手机号掩码输出。
 */
public final class JsonLogFormatter implements StructuredLogFormatter<ILoggingEvent> {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final String service;
    private final String env;

    public JsonLogFormatter(Environment environment) {
        this.service = environment.getProperty("app.service-name", "app");
        this.env = environment.getProperty("app.env", "development");
    }

    @Override
    public String format(ILoggingEvent event) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("ts", Instants.format(Instant.ofEpochMilli(event.getTimeStamp())));
        line.put("level", level(event.getLevel()));
        line.put("msg", Masking.mask(event.getFormattedMessage()));
        line.put("service", service);
        line.put("env", env);
        Map<String, String> mdc = event.getMDCPropertyMap();
        line.put("request_id", mdc.get("request_id"));
        line.put("trace_id", mdc.get("traceId"));
        line.put("span_id", mdc.get("spanId"));
        line.put("logger", event.getLoggerName());
        if (event.getKeyValuePairs() != null) {
            for (KeyValuePair pair : event.getKeyValuePairs()) {
                line.put(pair.key, pair.value instanceof String text ? Masking.mask(text) : pair.value);
            }
        }
        IThrowableProxy error = event.getThrowableProxy();
        if (error != null) {
            line.put("error", Masking.mask(ThrowableProxyUtil.asString(error)));
        }
        return JSON.writeValueAsString(line) + "\n";
    }

    static String level(Level level) {
        return switch (level.toInt()) {
            case Level.ERROR_INT -> "error";
            case Level.WARN_INT -> "warn";
            case Level.INFO_INT -> "info";
            default -> "debug";
        };
    }
}
