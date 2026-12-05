package tech.xingyunqi.template.platform.ratelimit;

import java.time.Duration;
import java.util.List;

/** 约定 §11.6 共享限流规则。 */
public final class SharedRules {

    public static final RateLimitRule AUTH_LOGIN = shared("auth-login", 20, Duration.ofMinutes(1), 10);
    public static final RateLimitRule AUTH_LOGIN_ACCOUNT = shared("auth-login-account", 10, Duration.ofHours(1), 5);
    public static final RateLimitRule AUTH_REGISTER = shared("auth-register", 10, Duration.ofHours(1), 3);
    public static final RateLimitRule AUTH_MAIL = shared("auth-mail", 5, Duration.ofHours(1), 3);
    public static final RateLimitRule AUTH_SMS = shared("auth-sms", 10, Duration.ofHours(1), 5);
    public static final RateLimitRule AUTH_MAIL_ACCOUNT = shared("auth-mail-account", 3, Duration.ofHours(1), 2);
    public static final RateLimitRule AUTH_PASSWORD_VERIFY =
            shared("auth-password-verify", 5, Duration.ofMinutes(15), 5);
    public static final RateLimitRule AUTH_REFRESH = shared("auth-refresh", 30, Duration.ofMinutes(1), 10);

    public static final List<RateLimitRule> ALL = List.of(
            AUTH_LOGIN,
            AUTH_LOGIN_ACCOUNT,
            AUTH_REGISTER,
            AUTH_MAIL,
            AUTH_SMS,
            AUTH_MAIL_ACCOUNT,
            AUTH_PASSWORD_VERIFY,
            AUTH_REFRESH);

    private SharedRules() {}

    private static RateLimitRule shared(String name, int rate, Duration period, int burst) {
        return new RateLimitRule(name, rate, period, burst, true);
    }
}
