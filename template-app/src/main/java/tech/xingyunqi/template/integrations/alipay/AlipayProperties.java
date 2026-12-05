package tech.xingyunqi.template.integrations.alipay;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.StringUtils;

/** {@code ALIPAY_APP_ID}、{@code ALIPAY_PRIVATE_KEY}（PKCS#8）、{@code ALIPAY_PUBLIC_KEY}（X.509）都设置时启用支付宝登录。 */
@ConfigurationProperties("app.alipay")
public record AlipayProperties(
        @Nullable String appId,
        @Nullable String privateKey,
        @Nullable String publicKey,

        @DefaultValue("https://openapi.alipay.com/gateway.do")
        String gateway) {

    public boolean enabled() {
        return StringUtils.hasText(appId) && StringUtils.hasText(privateKey) && StringUtils.hasText(publicKey);
    }
}
