package tech.xingyunqi.template.platform.config;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.context.annotation.Conditional;

/** 配置项存在且不是空白字符串时匹配。 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
@Conditional(OnTextCondition.class)
public @interface ConditionalOnText {

    /** 配置项名（canonical 形式，如 {@code app.mail.host}）。 */
    String value();
}
