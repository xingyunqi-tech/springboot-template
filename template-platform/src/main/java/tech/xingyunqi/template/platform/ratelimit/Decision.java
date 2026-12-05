package tech.xingyunqi.template.platform.ratelimit;

/** 一次判定：{@code limit} 为突发值，{@code remaining} 为还可连续通过的次数，时间均为毫秒。 */
public record Decision(boolean allowed, int limit, long remaining, long resetMillis, long retryAfterMillis) {

    public long resetSeconds() {
        return ceilSeconds(resetMillis);
    }

    public long retryAfterSeconds() {
        return Math.max(1, ceilSeconds(retryAfterMillis));
    }

    private static long ceilSeconds(long millis) {
        return millis <= 0 ? 0 : Math.ceilDiv(millis, 1000L);
    }

    /** 共享存储不可用时私有规则放行。 */
    static Decision unlimited(int limit) {
        return new Decision(true, limit, limit, 0, 0);
    }
}
