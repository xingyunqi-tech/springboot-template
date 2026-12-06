package tech.xingyunqi.template.audit.web;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tech.xingyunqi.template.audit.AuditService;
import tech.xingyunqi.template.platform.ratelimit.ClientIps;

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class AuditWebConfiguration implements WebMvcConfigurer {

    private final AuditService audit;
    private final ClientIps clientIps;

    AuditWebConfiguration(AuditService audit, ClientIps clientIps) {
        this.audit = audit;
        this.clientIps = clientIps;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new AuditInterceptor(audit, clientIps));
    }
}
