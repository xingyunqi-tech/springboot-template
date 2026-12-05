package tech.xingyunqi.template.platform.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** {@code RATE_LIMIT_ENABLED}（只影响私有规则）与 {@code RATE_LIMIT_DEFAULT}。 */
@ConfigurationProperties("app.rate-limit")
public record RateLimitProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("600/1m,100") String defaultRule) {}
