package tech.xingyunqi.template.auth.provider;

import java.util.Locale;
import java.util.Optional;

/** 约定 §11.1 第三方登录 provider。 */
public enum AuthProvider {
    WECHAT_MINIAPP,
    WECHAT_APP,
    ALIPAY;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public boolean wechat() {
        return this == WECHAT_MINIAPP || this == WECHAT_APP;
    }

    public static Optional<AuthProvider> fromId(String id) {
        for (AuthProvider provider : values()) {
            if (provider.id().equals(id)) {
                return Optional.of(provider);
            }
        }
        return Optional.empty();
    }
}
