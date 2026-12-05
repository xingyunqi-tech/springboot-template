package tech.xingyunqi.template.platform.redis;

/** 约定 §10：除吊销键与限流键外，Redis 键一律带 {@code {OTEL_SERVICE_NAME}:} 前缀。 */
public record RedisKeys(String serviceName) {

    public String key(String suffix) {
        return serviceName + ":" + suffix;
    }
}
