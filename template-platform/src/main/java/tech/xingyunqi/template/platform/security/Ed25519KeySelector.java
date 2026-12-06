package tech.xingyunqi.template.platform.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.KeySourceException;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKMatcher;
import com.nimbusds.jose.jwk.JWKSelector;
import com.nimbusds.jose.jwk.KeyType;
import com.nimbusds.jose.jwk.OctetKeyPair;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.JWSKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import java.security.Key;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 约定 §5.1：头部必须有 {@code kid} 且算法在接受集合内，只选 {@code kty: OKP}、{@code crv: Ed25519} 的 JWK。取 JWK 集失败（含刷新被节流）时：
 * {@link #KNOWN_FOR} 内成功取到过 JWK 集则视为无匹配密钥，否则抛出异常。
 */
public final class Ed25519KeySelector implements JWSKeySelector<SecurityContext> {

    static final Duration KNOWN_FOR = Duration.ofMillis(JWKSourceBuilder.DEFAULT_CACHE_TIME_TO_LIVE);

    private final JWKSource<SecurityContext> source;
    private final Set<JWSAlgorithm> accepted;
    private final AtomicLong lastLoaded = new AtomicLong();
    private volatile boolean loaded;

    public Ed25519KeySelector(JWKSource<SecurityContext> source, Set<JWSAlgorithm> accepted) {
        this.source = source;
        this.accepted = Set.copyOf(accepted);
    }

    @Override
    public List<? extends Key> selectJWSKeys(JWSHeader header, SecurityContext context) throws KeySourceException {
        String kid = header.getKeyID();
        if (kid == null || kid.isEmpty() || !accepted.contains(header.getAlgorithm())) {
            return List.of();
        }
        JWKMatcher matcher = new JWKMatcher.Builder()
                .keyID(kid)
                .keyType(KeyType.OKP)
                .curve(Curve.Ed25519)
                .build();
        List<JWK> matches;
        try {
            matches = source.get(new JWKSelector(matcher), context);
        } catch (KeySourceException e) {
            if (loaded && System.nanoTime() - lastLoaded.get() < KNOWN_FOR.toNanos()) {
                return List.of();
            }
            throw e;
        }
        lastLoaded.set(System.nanoTime());
        loaded = true;
        List<Key> keys = new ArrayList<>();
        for (JWK jwk : matches) {
            if (jwk instanceof OctetKeyPair okp) {
                keys.add(Ed25519Keys.toPublicKey(okp.getX().decode()));
            }
        }
        return keys;
    }
}
