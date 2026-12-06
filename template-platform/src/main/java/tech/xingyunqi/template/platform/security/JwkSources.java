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
import com.nimbusds.jose.util.DefaultResourceRetriever;
import java.net.URI;
import java.net.URL;
import java.time.Duration;
import java.util.List;

/** 签发服务的本地公钥集与验证服务的远程 JWKS（缓存，未知 {@code kid} 刷新，每 30 秒最多请求两次，连接与读取超时各 3 秒）。 */
public final class JwkSources {

    public static final Duration MIN_REFRESH_INTERVAL = Duration.ofSeconds(30);
    static final Duration TIMEOUT = Duration.ofSeconds(3);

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
        return remote(url, MIN_REFRESH_INTERVAL);
    }

    /** 缓存远程 JWK 集；遇到未知 {@code kid} 时刷新，每个 {@code minRefreshInterval} 内最多请求两次。 */
    static JWKSource<SecurityContext> remote(String url, Duration minRefreshInterval) {
        try {
            URL location = URI.create(url).toURL();
            return JWKSourceBuilder.<SecurityContext>create(
                            location,
                            new DefaultResourceRetriever(
                                    (int) TIMEOUT.toMillis(),
                                    (int) TIMEOUT.toMillis(),
                                    JWKSourceBuilder.DEFAULT_HTTP_SIZE_LIMIT))
                    .rateLimited(minRefreshInterval.toMillis())
                    .build();
        } catch (java.net.MalformedURLException | IllegalArgumentException e) {
            throw new IllegalArgumentException("AUTH_JWKS_URL is not a valid URL", e);
        }
    }
}
