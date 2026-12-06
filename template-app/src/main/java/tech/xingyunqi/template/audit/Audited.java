package tech.xingyunqi.template.audit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** handler 成功响应（2xx）后写一条审计日志。资源 id 取 {@code AuditResource.set} 设置的值，否则取路径变量 {@code id}；写入失败只记录日志。 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Audited {

    String action();

    String resourceType();
}
