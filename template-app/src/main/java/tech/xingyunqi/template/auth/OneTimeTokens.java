package tech.xingyunqi.template.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tech.xingyunqi.template.auth.persistence.OneTimeTokenEntity;
import tech.xingyunqi.template.auth.persistence.OneTimeTokenRepository;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;

/** 约定 §11.1 一次性令牌：只存 SHA-256，使用一次即失效，同类新令牌签发后旧令牌失效。 */
@Component
@ConditionalOnText("app.auth.signing-key")
public class OneTimeTokens {

    /** 用途与有效期。 */
    public enum Purpose {
        VERIFY_EMAIL(Duration.ofHours(24)),
        RESET_PASSWORD(Duration.ofMinutes(30));

        private final Duration ttl;

        Purpose(Duration ttl) {
            this.ttl = ttl;
        }

        public Duration ttl() {
            return ttl;
        }

        String code() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private static final SecureRandom RANDOM = new SecureRandom();

    private final OneTimeTokenRepository tokens;
    private final Clock clock;

    public OneTimeTokens(OneTimeTokenRepository tokens, Clock clock) {
        this.tokens = tokens;
        this.clock = clock;
    }

    /** 返回令牌明文。 */
    @Transactional
    public String issue(UUID userId, Purpose purpose) {
        Instant now = now();
        tokens.invalidate(userId, purpose.code(), now);
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tokens.save(
                new OneTimeTokenEntity(null, userId, purpose.code(), hash(token), now.plus(purpose.ttl()), null, null));
        return token;
    }

    /** 令牌无效、已用或过期时 422 {@code auth.verificationTokenInvalid}；不消费。 */
    public void check(String token, Purpose purpose) {
        Instant now = now();
        boolean valid = tokens.findByTokenHash(hash(token))
                .filter(found -> found.purpose().equals(purpose.code())
                        && found.usedAt() == null
                        && found.expiresAt().isAfter(now))
                .isPresent();
        if (!valid) {
            throw new AppException(ErrorCode.AUTH_VERIFICATION_TOKEN_INVALID);
        }
    }

    /** 消费令牌并返回用户 id；无效、已用或过期时 422 {@code auth.verificationTokenInvalid}。 */
    @Transactional
    public UUID consume(String token, Purpose purpose) {
        Instant now = now();
        OneTimeTokenEntity entity = tokens.findByTokenHash(hash(token))
                .filter(found -> found.purpose().equals(purpose.code()))
                .orElseThrow(() -> new AppException(ErrorCode.AUTH_VERIFICATION_TOKEN_INVALID));
        if (entity.id() == null || tokens.consume(entity.id(), now) == 0) {
            throw new AppException(ErrorCode.AUTH_VERIFICATION_TOKEN_INVALID);
        }
        return entity.userId();
    }

    static byte[] hash(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Transactional
    public int deleteExpired() {
        return tokens.deleteExpiredBefore(now());
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
