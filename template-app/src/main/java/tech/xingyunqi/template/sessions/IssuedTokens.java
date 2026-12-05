package tech.xingyunqi.template.sessions;

import java.util.UUID;

/** 一次登录或刷新签发的令牌对。 */
public record IssuedTokens(UUID userId, UUID sessionId, String accessToken, String refreshToken, long expiresIn) {}
