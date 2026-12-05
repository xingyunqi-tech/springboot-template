package tech.xingyunqi.template.platform.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 与 {@code @PermitAll} 一起标在 handler 上：携带有效令牌时按已认证处理，无效或过期令牌按匿名处理；此时 {@link CurrentUser#require()} 按令牌失败原因返回 401
 * {@code auth.tokenExpired} / {@code common.unauthorized}。
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.METHOD, ElementType.TYPE})
public @interface OptionalAuthentication {}
