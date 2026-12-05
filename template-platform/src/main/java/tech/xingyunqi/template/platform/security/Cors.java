package tech.xingyunqi.template.platform.security;

import java.util.List;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import tech.xingyunqi.template.platform.config.PlatformProperties;

/** 约定 §6 CORS：生产按 {@code CORS_ORIGINS}，其余环境允许任意来源；不发送 {@code Access-Control-Allow-Credentials}。 */
public final class Cors {

    public static final List<String> ALLOWED_HEADERS = List.of(
            "Authorization",
            "Content-Type",
            "Accept-Language",
            "X-Request-Id",
            "Idempotency-Key",
            "traceparent",
            "tracestate");
    public static final List<String> EXPOSED_HEADERS =
            List.of("X-Request-Id", "Retry-After", "X-RateLimit-Limit", "X-RateLimit-Remaining", "X-RateLimit-Reset");
    public static final List<String> METHODS = List.of("GET", "POST", "PUT", "PATCH", "DELETE");

    private Cors() {}

    public static CorsConfigurationSource source(PlatformProperties properties) {
        CorsConfiguration config = new CorsConfiguration();
        if (properties.production()) {
            config.setAllowedOrigins(properties.corsOrigins());
        } else {
            config.setAllowedOriginPatterns(List.of("*"));
        }
        config.setAllowedHeaders(ALLOWED_HEADERS);
        config.setExposedHeaders(EXPOSED_HEADERS);
        config.setAllowedMethods(METHODS);
        config.setAllowCredentials(false);
        config.setMaxAge(600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
