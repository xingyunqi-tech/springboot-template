package tech.xingyunqi.template.integrations.wechat;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code WECHAT_APP_ID} / {@code WECHAT_APP_SECRET}（APP OAuth 登录）、{@code WECHAT_MINI_APP_ID} /
 * {@code WECHAT_MINI_APP_SECRET}（小程序）； {@code apiBase} 为微信接口根地址。
 */
@ConfigurationProperties("app.wechat")
public record WechatProperties(
        @Nullable String appId,
        @Nullable String appSecret,
        @Nullable String miniAppId,
        @Nullable String miniAppSecret,
        @Nullable String apiBase) {

    public static final String DEFAULT_API_BASE = "https://api.weixin.qq.com";

    public String apiBaseOrDefault() {
        return apiBase == null || apiBase.isEmpty() ? DEFAULT_API_BASE : apiBase;
    }
}
