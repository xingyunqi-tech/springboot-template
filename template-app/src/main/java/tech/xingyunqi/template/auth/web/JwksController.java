package tech.xingyunqi.template.auth.web;

import io.swagger.v3.oas.annotations.Hidden;
import jakarta.annotation.security.PermitAll;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.security.AuthProperties;
import tech.xingyunqi.template.platform.security.Ed25519Keys;
import tech.xingyunqi.template.platform.web.NoApiPrefix;
import tech.xingyunqi.template.platform.web.RawResponse;

/** 约定 §5.1 JWKS：当前签名公钥与 {@code AUTH_VERIFY_KEYS}，按 kid 去重。 */
@Hidden
@NoApiPrefix
@RawResponse
@RestController
@ConditionalOnText("app.auth.signing-key")
public class JwksController {

    private final Map<String, Object> jwks;

    public JwksController(Ed25519Keys.SigningKey key, AuthProperties properties) {
        Map<String, Map<String, String>> keys = new LinkedHashMap<>();
        Map<String, String> signing = Ed25519Keys.jwk(key.publicKey());
        keys.put(signing.get("kid"), signing);
        properties.verifyKeys().forEach(pem -> {
            Map<String, String> jwk = Ed25519Keys.jwk(Ed25519Keys.parsePublic(pem));
            keys.putIfAbsent(jwk.get("kid"), jwk);
        });
        Map<String, Object> document = new LinkedHashMap<>();
        document.put("keys", List.copyOf(keys.values()));
        this.jwks = Map.copyOf(document);
    }

    @PermitAll
    @GetMapping("/.well-known/jwks.json")
    public ResponseEntity<Map<String, Object>> jwks() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)))
                .body(jwks);
    }
}
