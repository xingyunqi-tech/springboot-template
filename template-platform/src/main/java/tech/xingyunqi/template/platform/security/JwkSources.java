package tech.xingyunqi.template.platform.security;

import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.OctetKeyPair;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.Base64URL;
import java.net.URI;
import java.net.URL;
import java.time.Duration;
import java.util.List;

/** 签发服务的本地公钥集与验证服务的远程 JWKS（缓存，未知 {@code kid} 刷新，刷新间隔不少于 30 秒）。 */
public final class JwkSources {

    public static final Duration MIN_REFRESH_INTERVAL = Duration.ofSeconds(30);

    private JwkSources() {}

    public static JWKSource<SecurityContext> local(List<byte[]> publicKeys) {
        List<JWK> keys = publicKeys.stream()
                .<JWK>map(key -> new OctetKeyPair.Builder(Curve.Ed25519, Base64URL.encode(key))
                        .keyID(Ed25519Keys.kid(key))
                        .build())
                .toList();
        return new ImmutableJWKSet<>(new JWKSet(keys));
    }

    public static JWKSource<SecurityContext> remote(String url) {
        try {
            URL location = URI.create(url).toURL();
            return JWKSourceBuilder.<SecurityContext>create(location)
                    .rateLimited(MIN_REFRESH_INTERVAL.toMillis())
                    .build();
        } catch (java.net.MalformedURLException | IllegalArgumentException e) {
            throw new IllegalArgumentException("AUTH_JWKS_URL is not a valid URL", e);
        }
    }
}
