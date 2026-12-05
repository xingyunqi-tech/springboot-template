package tech.xingyunqi.template.platform.ratelimit;

import org.jspecify.annotations.Nullable;

/** GCRA 计算，与 Redis 脚本相同；TAT 为 Unix 毫秒。 */
public final class Gcra {

    /** 判定与放行后应写回的 TAT（拒绝时为 null）。 */
    public record Outcome(Decision decision, @Nullable Long tat) {}

    private Gcra() {}

    public static Outcome consume(@Nullable Long storedTat, long now, long interval, int burst) {
        long tat = storedTat == null ? now : Math.max(storedTat, now);
        long next = tat + interval;
        long allowAt = next - burst * interval;
        if (now < allowAt) {
            return new Outcome(new Decision(false, burst, 0, tat - now, allowAt - now), null);
        }
        return new Outcome(new Decision(true, burst, (now - allowAt) / interval, next - now, 0), next);
    }

    public static Decision peek(@Nullable Long storedTat, long now, long interval, int burst) {
        Decision decision = consume(storedTat, now, interval, burst).decision();
        if (!decision.allowed()) {
            return decision;
        }
        long tat = storedTat == null ? now : Math.max(storedTat, now);
        return new Decision(true, burst, decision.remaining() + 1, tat - now, 0);
    }
}
