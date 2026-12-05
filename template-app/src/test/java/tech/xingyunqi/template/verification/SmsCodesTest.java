package tech.xingyunqi.template.verification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tech.xingyunqi.template.integrations.sms.SmsProperties;
import tech.xingyunqi.template.kv.ExpiringStores;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.redis.RedisKeys;
import tech.xingyunqi.template.support.MutableClock;

class SmsCodesTest {

    static final String PHONE = "+8613800000000";

    final MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
    final List<String> sent = new ArrayList<>();
    final SmsCodes codes = new SmsCodes(
            ExpiringStores.memory(clock),
            new RedisKeys("test"),
            (phone, code) -> sent.add(code),
            new SmsProperties(null, null, null, null, "dysmsapi.aliyuncs.com", false),
            clock);

    @Test
    void acceptsSentCodeOnceForItsScene() {
        codes.send(PHONE, SmsScene.LOGIN);
        String code = sent.getLast();
        assertThatThrownBy(() -> codes.verify(PHONE, SmsScene.BIND_PHONE, code))
                .satisfies(error -> key(error, "auth.verificationCodeInvalid"));
        assertThatCode(() -> codes.verify(PHONE, SmsScene.LOGIN, code)).doesNotThrowAnyException();
        assertThatThrownBy(() -> codes.verify(PHONE, SmsScene.LOGIN, code))
                .satisfies(error -> key(error, "auth.verificationCodeInvalid"));
    }

    @Test
    void expiresCodeAfterFiveMinutes() {
        codes.send(PHONE, SmsScene.LOGIN);
        clock.advance(Duration.ofMinutes(5).plusSeconds(1));
        assertThatThrownBy(() -> codes.verify(PHONE, SmsScene.LOGIN, sent.getLast()))
                .satisfies(error -> key(error, "auth.verificationCodeInvalid"));
    }

    @Test
    void invalidatesCodeAfterFiveAttempts() {
        codes.send(PHONE, SmsScene.LOGIN);
        String code = sent.getLast();
        String wrong = code.equals("000000") ? "111111" : "000000";
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> codes.verify(PHONE, SmsScene.LOGIN, wrong)).isInstanceOf(AppException.class);
        }
        assertThatThrownBy(() -> codes.verify(PHONE, SmsScene.LOGIN, code))
                .satisfies(error -> key(error, "auth.verificationCodeInvalid"));
    }

    @Test
    void enforcesCooldownAndDailyLimit() {
        codes.send(PHONE, SmsScene.LOGIN);
        assertThatThrownBy(() -> codes.send(PHONE, SmsScene.LOGIN))
                .satisfies(error -> key(error, "auth.sendTooFrequent"));
        for (int i = 1; i < 10; i++) {
            clock.advance(Duration.ofSeconds(61));
            codes.send(PHONE, SmsScene.LOGIN);
        }
        clock.advance(Duration.ofSeconds(61));
        long untilMidnight = Duration.between(clock.instant(), Instant.parse("2026-01-02T00:00:00Z"))
                .toSeconds();
        assertThatThrownBy(() -> codes.send(PHONE, SmsScene.LOGIN)).satisfies(error -> {
            key(error, "auth.sendTooFrequent");
            assertThat(((AppException) error).retryAfterSeconds()).isEqualTo(untilMidnight);
        });
    }

    @Test
    void releasesCooldownWhenSendingFails() {
        SmsCodes failing = new SmsCodes(
                ExpiringStores.memory(clock),
                new RedisKeys("test"),
                (phone, code) -> {
                    throw new IllegalStateException("gateway down");
                },
                new SmsProperties(null, null, null, null, "dysmsapi.aliyuncs.com", false),
                clock);
        assertThatThrownBy(() -> failing.send(PHONE, SmsScene.LOGIN)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> failing.send(PHONE, SmsScene.LOGIN)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void locksPhoneForAnHourAfterTenFailures() {
        for (int i = 0; i < 10; i++) {
            assertThatThrownBy(() -> codes.verify(PHONE, SmsScene.LOGIN, "000000"))
                    .satisfies(error -> key(error, "auth.verificationCodeInvalid"));
        }
        codes.send(PHONE, SmsScene.LOGIN);
        assertThatThrownBy(() -> codes.verify(PHONE, SmsScene.LOGIN, sent.getLast()))
                .satisfies(error -> key(error, "auth.verificationLocked"));
        clock.advance(Duration.ofHours(1).plusSeconds(1));
        codes.send(PHONE, SmsScene.LOGIN);
        assertThatCode(() -> codes.verify(PHONE, SmsScene.LOGIN, sent.getLast()))
                .doesNotThrowAnyException();
    }

    private static void key(Throwable error, String key) {
        assertThat(((AppException) error).errorCode().key()).isEqualTo(key);
    }
}
