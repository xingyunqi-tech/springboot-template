package tech.xingyunqi.template.integrations.wechat;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.StringUtils;

/** {@code WECHAT_MINI_APP_*} 都设置时启用小程序登录与微信手机号，{@code WECHAT_APP_*} 都设置时启用 APP 登录。 */
@ConfigurationProperties("app.wechat")
public record WechatProperties(
        @Nullable String miniAppId,
        @Nullable String miniAppSecret,
        @Nullable String appId,
        @Nullable String appSecret,
        @DefaultValue("https://api.weixin.qq.com") String apiBase) {

    public boolean miniAppEnabled() {
        return StringUtils.hasText(miniAppId) && StringUtils.hasText(miniAppSecret);
    }

    public boolean appEnabled() {
        return StringUtils.hasText(appId) && StringUtils.hasText(appSecret);
    }
}
