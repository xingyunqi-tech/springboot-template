package tech.xingyunqi.template.files.web;

import jakarta.servlet.MultipartConfigElement;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.servlet.MultipartConfigFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.util.unit.DataSize;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tech.xingyunqi.template.files.FilePurposes;
import tech.xingyunqi.template.platform.security.CurrentUser;

/** multipart 上限取所有用途上限的最大值（超出时 413 {@code file.tooLarge}），请求体另留 64 KiB 给表单字段。 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class FilesConfiguration {

    @Bean
    MultipartConfigElement multipartConfigElement(FilePurposes purposes) {
        MultipartConfigFactory factory = new MultipartConfigFactory();
        factory.setMaxFileSize(DataSize.ofBytes(purposes.maxBytes()));
        factory.setMaxRequestSize(DataSize.ofBytes(purposes.maxBytes() + (64L << 10)));
        factory.setFileSizeThreshold(DataSize.ofKilobytes(256));
        return factory.createMultipartConfig();
    }

    /** multipart 按需解析（{@code spring.servlet.multipart.resolve-lazily}），未认证的上传不读取请求体，直接 401。 */
    @Bean
    WebMvcConfigurer authenticatedUploads() {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(new HandlerInterceptor() {
                            @Override
                            public boolean preHandle(
                                    HttpServletRequest request, HttpServletResponse response, Object handler) {
                                if (HttpMethod.POST.matches(request.getMethod())) {
                                    CurrentUser.require();
                                }
                                return true;
                            }
                        })
                        .addPathPatterns(FileController.UPLOAD_PATH);
            }
        };
    }
}
