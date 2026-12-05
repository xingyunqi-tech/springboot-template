package tech.xingyunqi.template.auth;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** {@code APP_FRONTEND_URL} 与邮件链接路径；生产环境的签发角色必须设置 {@code APP_FRONTEND_URL}。 */
@ConfigurationProperties("app.identity")
public record IdentityProperties(
        @Nullable String frontendUrl,
        @DefaultValue("/verify-email") String verifyEmailPath,
        @DefaultValue("/reset-password") String resetPasswordPath) {

    public String link(String path, String token) {
        String base = frontendUrl == null ? "" : frontendUrl.replaceAll("/+$", "");
        return base + path + "?token=" + token;
    }
}
