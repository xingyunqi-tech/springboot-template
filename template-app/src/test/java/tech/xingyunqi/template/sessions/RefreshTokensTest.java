package tech.xingyunqi.template.sessions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class RefreshTokensTest {

    @Test
    void generatesUrlSafe32ByteTokens() {
        String token = RefreshTokens.generate();
        assertThat(Base64.getUrlDecoder().decode(token)).hasSize(32);
        assertThat(token).doesNotContain("=", "+", "/");
        assertThat(RefreshTokens.generate()).isNotEqualTo(token);
        assertThat(RefreshTokens.hash(token)).hasSize(32).isEqualTo(RefreshTokens.hash(token));
    }

    @Test
    void decryptsGracePayloadOnlyWithOriginalRefreshToken() throws GeneralSecurityException {
        String token = RefreshTokens.generate();
        byte[] payload = RefreshTokens.encrypt(token, "pair".getBytes(StandardCharsets.UTF_8));
        assertThat(new String(RefreshTokens.decrypt(token, payload), StandardCharsets.UTF_8))
                .isEqualTo("pair");
        assertThat(RefreshTokens.encrypt(token, "pair".getBytes(StandardCharsets.UTF_8)))
                .isNotEqualTo(payload);
        assertThatThrownBy(() -> RefreshTokens.decrypt(RefreshTokens.generate(), payload))
                .isInstanceOf(GeneralSecurityException.class);
        assertThatThrownBy(() -> RefreshTokens.decrypt(token, new byte[4]))
                .isInstanceOf(GeneralSecurityException.class);
    }
}
