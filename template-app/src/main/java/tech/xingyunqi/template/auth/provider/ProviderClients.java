package tech.xingyunqi.template.auth.provider;

import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Component;
import tech.xingyunqi.template.integrations.alipay.AlipayClient;
import tech.xingyunqi.template.integrations.alipay.AlipayProperties;
import tech.xingyunqi.template.integrations.wechat.WechatClient;
import tech.xingyunqi.template.integrations.wechat.WechatProperties;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;

/** 按凭据配置启用 provider，并用 {@code code} 换取第三方身份。 */
@Component
@ConditionalOnText("app.auth.signing-key")
public class ProviderClients {

    private final WechatProperties wechatProperties;
    private final AlipayProperties alipayProperties;
    private final WechatClient wechat;
    private final AlipayClient alipay;

    public ProviderClients(
            WechatProperties wechatProperties,
            AlipayProperties alipayProperties,
            WechatClient wechat,
            AlipayClient alipay) {
        this.wechatProperties = wechatProperties;
        this.alipayProperties = alipayProperties;
        this.wechat = wechat;
        this.alipay = alipay;
    }

    public boolean enabled(AuthProvider provider) {
        return switch (provider) {
            case WECHAT_MINIAPP -> wechatProperties.miniAppEnabled();
            case WECHAT_APP -> wechatProperties.appEnabled();
            case ALIPAY -> alipayProperties.enabled();
        };
    }

    public List<AuthProvider> enabled() {
        return Arrays.stream(AuthProvider.values()).filter(this::enabled).toList();
    }

    /** 未知或未启用的 provider 404 {@code auth.providerDisabled}。 */
    public AuthProvider require(String id) {
        return AuthProvider.fromId(id)
                .filter(this::enabled)
                .orElseThrow(() -> new AppException(ErrorCode.AUTH_PROVIDER_DISABLED));
    }

    public ProviderIdentity exchange(AuthProvider provider, String code) {
        return switch (provider) {
            case WECHAT_MINIAPP -> wechat(wechat.miniAppLogin(code));
            case WECHAT_APP -> wechat(wechat.appLogin(code));
            case ALIPAY -> new ProviderIdentity(alipay.userId(code), null);
        };
    }

    private static ProviderIdentity wechat(WechatClient.WechatUser user) {
        return new ProviderIdentity(user.openId(), user.unionId());
    }
}
