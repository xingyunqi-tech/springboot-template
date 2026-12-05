package tech.xingyunqi.template.platform.ratelimit;

import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** GCRA 规则：{@code rate} 次 / {@code period}，突发 {@code burst}；{@code shared} 为约定 §11.6 的共享规则。 */
public record RateLimitRule(String name, int rate, Duration period, int burst, boolean shared) {

    private static final Pattern SPEC = Pattern.compile("^(\\d+)/(\\d+)([smh]),(\\d+)$");

    public RateLimitRule {
        if (rate < 1 || burst < 1 || period.isZero() || period.isNegative()) {
            throw new IllegalArgumentException("Invalid rate limit rule " + name);
        }
    }

    /** 两次放行之间的间隔（毫秒）。 */
    public long intervalMillis() {
        return Math.max(1, period.toMillis() / rate);
    }

    public String key(String subject) {
        return "rl:" + name + ":" + subject;
    }

    /** 解析 {@code RATE_LIMIT_DEFAULT} 形式的 {@code 600/1m,100}。 */
    public static RateLimitRule parse(String name, String spec, boolean shared) {
        Matcher matcher = SPEC.matcher(spec.replace(" ", ""));
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Rate limit must look like 600/1m,100; got \"" + spec + "\"");
        }
        long amount = Long.parseLong(matcher.group(2));
        Duration period = switch (matcher.group(3)) {
            case "s" -> Duration.ofSeconds(amount);
            case "m" -> Duration.ofMinutes(amount);
            default -> Duration.ofHours(amount);
        };
        return new RateLimitRule(
                name, Integer.parseInt(matcher.group(1)), period, Integer.parseInt(matcher.group(4)), shared);
    }
}
