package tech.xingyunqi.template.sessions;

import org.jspecify.annotations.Nullable;

/** 发起登录或刷新的客户端；{@code ip} 已按 {@code TRUSTED_PROXIES} 解析。 */
public record ClientInfo(String ip, @Nullable String userAgent) {

    static final int USER_AGENT_MAX = 512;

    public ClientInfo {
        if (userAgent != null && userAgent.length() > USER_AGENT_MAX) {
            userAgent = userAgent.substring(0, USER_AGENT_MAX);
        }
    }
}
