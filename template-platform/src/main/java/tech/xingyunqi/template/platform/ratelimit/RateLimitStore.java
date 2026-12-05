package tech.xingyunqi.template.platform.ratelimit;

/** 规则状态存储：Redis（约定 §7 的键与值）或进程内。 */
public interface RateLimitStore {

    Decision consume(String key, long interval, int burst);

    /** 不计数地判断下一次是否会被拒绝。 */
    Decision peek(String key, long interval, int burst);

    void reset(String key);
}
