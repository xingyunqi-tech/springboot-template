package tech.xingyunqi.template.platform.idempotency;

import java.time.Duration;
import java.util.Optional;

/** 幂等记录存储：Redis 或进程内。 */
public interface IdempotencyStore {

    Optional<IdempotencyRecord> get(String key);

    /** 键不存在时写入并返回 true。 */
    boolean begin(String key, IdempotencyRecord pending, Duration ttl);

    void complete(String key, IdempotencyRecord done, Duration ttl);

    void release(String key);
}
