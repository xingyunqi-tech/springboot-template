package tech.xingyunqi.template.platform.ratelimit;

import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

/** 约定 §7：键 {@code rl:{规则}:{主体}}，值为 TAT（Unix 毫秒整数串），{@code PX = TAT - now}，{@code now} 由脚本内 {@code TIME} 取得。 */
public final class RedisRateLimitStore implements RateLimitStore {

    private static final String NOW = "local t = redis.call('TIME')\n"
            + "local now = tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)\n"
            + "local interval = tonumber(ARGV[1])\n"
            + "local burst = tonumber(ARGV[2])\n"
            + "local stored = redis.call('GET', KEYS[1])\n"
            + "local tat = now\n"
            + "if stored then tat = math.max(tonumber(stored), now) end\n"
            + "local nextTat = tat + interval\n"
            + "local allowAt = nextTat - burst * interval\n";

    static final RedisScript<List<Long>> CONSUME = script(NOW
            + "if now < allowAt then return {0, 0, tat - now, allowAt - now} end\n"
            + "redis.call('SET', KEYS[1], string.format('%d', nextTat), 'PX', nextTat - now)\n"
            + "return {1, math.floor((now - allowAt) / interval), nextTat - now, 0}\n");

    static final RedisScript<List<Long>> PEEK = script(NOW
            + "if now < allowAt then return {0, 0, tat - now, allowAt - now} end\n"
            + "return {1, math.floor((now - allowAt) / interval) + 1, tat - now, 0}\n");

    private final StringRedisTemplate redis;

    public RedisRateLimitStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @SuppressWarnings("unchecked")
    private static RedisScript<List<Long>> script(String source) {
        return (RedisScript<List<Long>>) (RedisScript<?>) RedisScript.of(source, List.class);
    }

    @Override
    public Decision consume(String key, long interval, int burst) {
        return run(CONSUME, key, interval, burst);
    }

    @Override
    public Decision peek(String key, long interval, int burst) {
        return run(PEEK, key, interval, burst);
    }

    @Override
    public void reset(String key) {
        redis.delete(key);
    }

    private Decision run(RedisScript<List<Long>> script, String key, long interval, int burst) {
        List<Long> result = redis.execute(script, List.of(key), Long.toString(interval), Integer.toString(burst));
        if (result == null || result.size() != 4) {
            throw new IllegalStateException("Unexpected rate limit script result " + result);
        }
        return new Decision(result.get(0) == 1L, burst, result.get(1), result.get(2), result.get(3));
    }
}
