package tech.xingyunqi.template.verification;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import org.springframework.stereotype.Component;
import tech.xingyunqi.template.integrations.sms.SmsProperties;
import tech.xingyunqi.template.integrations.sms.SmsSender;
import tech.xingyunqi.template.kv.ExpiringStore;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;
import tech.xingyunqi.template.platform.redis.RedisKeys;

/**
 * 约定 §11.1 短信验证码：6 位数字，有效 5 分钟，与 {@code (phone, scene)} 绑定，单个验证码最多尝试 5 次；同一手机号冷却 60 秒、每日（UTC）最多 10 次；1 小时内累计失败 10 次锁定 1
 * 小时。{@code SMS_MOCK_MODE} 下验证码固定为 {@value #MOCK_CODE}。
 */
@Component
@ConditionalOnText("app.auth.signing-key")
public class SmsCodes {

    public static final String MOCK_CODE = "123456";
    static final Duration CODE_TTL = Duration.ofMinutes(5);
    static final int MAX_ATTEMPTS = 5;
    static final Duration COOLDOWN = Duration.ofSeconds(60);
    static final int DAILY_LIMIT = 10;
    static final Duration FAILURE_WINDOW = Duration.ofHours(1);
    static final int FAILURE_LIMIT = 10;
    static final Duration LOCK = Duration.ofHours(1);
    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ExpiringStore store;
    private final RedisKeys keys;
    private final SmsSender sender;
    private final SmsProperties properties;
    private final Clock clock;

    public SmsCodes(ExpiringStore store, RedisKeys keys, SmsSender sender, SmsProperties properties, Clock clock) {
        this.store = store;
        this.keys = keys;
        this.sender = sender;
        this.properties = properties;
        this.clock = clock;
    }

    /** 冷却中或超过当日上限时 429 {@code auth.sendTooFrequent}；发送失败时 502，不保留验证码与冷却。 */
    public void send(String phone, SmsScene scene) {
        String cooldown = keys.key("sms:cooldown:" + phone);
        if (!store.setIfAbsent(cooldown, "1", COOLDOWN)) {
            throw AppException.retryAfter(ErrorCode.AUTH_SEND_TOO_FREQUENT, seconds(store.ttl(cooldown)));
        }
        Instant now = clock.instant();
        String daily = keys.key("sms:daily:" + phone + ":" + DAY.format(now));
        if (store.increment(daily, Duration.ofDays(1)) > DAILY_LIMIT) {
            Instant midnight = now.atZone(ZoneOffset.UTC)
                    .toLocalDate()
                    .plusDays(1)
                    .atStartOfDay(ZoneOffset.UTC)
                    .toInstant();
            throw AppException.retryAfter(ErrorCode.AUTH_SEND_TOO_FREQUENT, seconds(Duration.between(now, midnight)));
        }
        String code = properties.mock() ? MOCK_CODE : String.format("%06d", RANDOM.nextInt(1_000_000));
        String codeKey = codeKey(phone, scene);
        store.set(codeKey, hash(phone, scene, code), CODE_TTL);
        store.delete(attemptsKey(phone, scene));
        try {
            sender.sendCode(phone, code);
        } catch (RuntimeException e) {
            store.delete(codeKey);
            store.delete(cooldown);
            throw e;
        }
    }

    /** 锁定中 429 {@code auth.verificationLocked}；不匹配、过期或超过尝试次数 422 {@code auth.verificationCodeInvalid}。 */
    public void verify(String phone, SmsScene scene, String code) {
        String lock = keys.key("sms:lock:" + phone);
        Duration locked = store.ttl(lock);
        if (!locked.isZero()) {
            throw AppException.retryAfter(ErrorCode.AUTH_VERIFICATION_LOCKED, seconds(locked));
        }
        String codeKey = codeKey(phone, scene);
        String expected = store.get(codeKey).orElse(null);
        if (expected != null
                && store.increment(attemptsKey(phone, scene), CODE_TTL) <= MAX_ATTEMPTS
                && MessageDigest.isEqual(
                        expected.getBytes(StandardCharsets.UTF_8),
                        hash(phone, scene, code).getBytes(StandardCharsets.UTF_8))
                && store.delete(codeKey)) {
            store.delete(attemptsKey(phone, scene));
            return;
        }
        String failures = keys.key("sms:fail:" + phone);
        if (store.increment(failures, FAILURE_WINDOW) >= FAILURE_LIMIT) {
            store.set(lock, "1", LOCK);
            store.delete(failures);
        }
        throw new AppException(ErrorCode.AUTH_VERIFICATION_CODE_INVALID);
    }

    private String codeKey(String phone, SmsScene scene) {
        return keys.key("sms:code:" + scene.code() + ":" + phone);
    }

    private String attemptsKey(String phone, SmsScene scene) {
        return keys.key("sms:attempts:" + scene.code() + ":" + phone);
    }

    static String hash(String phone, SmsScene scene, String code) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((scene.code() + ":" + phone + ":" + code).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static long seconds(Duration duration) {
        return Math.max(1, (duration.toMillis() + 999) / 1000);
    }
}
