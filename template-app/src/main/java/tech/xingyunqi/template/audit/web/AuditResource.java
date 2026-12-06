package tech.xingyunqi.template.audit.web;

import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/** 在 handler 内指定本次审计的资源 id（如新建资源的 id）。 */
public final class AuditResource {

    public static final String ATTRIBUTE = AuditResource.class.getName();

    private AuditResource() {}

    public static void set(Object id) {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes != null) {
            attributes.setAttribute(ATTRIBUTE, id.toString(), RequestAttributes.SCOPE_REQUEST);
        }
    }
}
