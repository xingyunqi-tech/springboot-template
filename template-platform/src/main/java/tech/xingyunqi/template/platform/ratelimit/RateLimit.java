package tech.xingyunqi.template.platform.ratelimit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 进入 handler 前按规则计数；账号、会话等需要业务数据的主体由 service 调用 {@link RateLimits}。 */
@Documented
@Repeatable(RateLimit.List.class)
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface RateLimit {

    String rule();

    Subject subject() default Subject.IP;

    enum Subject {
        IP,
        USER,
        USER_OR_IP
    }

    @Documented
    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.METHOD)
    @interface List {
        RateLimit[] value();
    }
}
