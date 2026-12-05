package tech.xingyunqi.template.platform.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 约定 §5.4：{@code auth_time} 距今超过 10 分钟时 403 {@code auth.reauthRequired}。 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
public @interface RequireRecentLogin {}
