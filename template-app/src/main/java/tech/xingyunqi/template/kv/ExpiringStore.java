package tech.xingyunqi.template.kv;

import java.time.Duration;
import java.util.Optional;

/** 带过期时间的键值存储：配置 {@code REDIS_URL} 时为 Redis，否则只在本进程内有效。键由调用方加 {@code {OTEL_SERVICE_NAME}:} 前缀。 */
public interface ExpiringStore {

    Optional<String> get(String key);

    void set(String key, String value, Duration ttl);

    /** 键不存在时写入并返回 true。 */
    boolean setIfAbsent(String key, String value, Duration ttl);

    /** 加一并返回新值；键新建时设置 {@code ttl}。 */
    long increment(String key, Duration ttl);

    /** 剩余有效期；键不存在时为 {@link Duration#ZERO}。 */
    Duration ttl(String key);

    /** 删除未过期的键时返回 true。 */
    boolean delete(String key);
}
