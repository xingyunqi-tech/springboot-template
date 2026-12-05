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
import com.nimbusds.jose.proc.JWSKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import java.security.Key;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** 约定 §5.1：头部必须有 {@code kid} 且算法在接受集合内，只选 {@code kty: OKP}、{@code crv: Ed25519} 的 JWK。 */
public final class Ed25519KeySelector implements JWSKeySelector<SecurityContext> {

    private final JWKSource<SecurityContext> source;
    private final Set<JWSAlgorithm> accepted;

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
        List<Key> keys = new ArrayList<>();
        for (JWK jwk : source.get(new JWKSelector(matcher), context)) {
            if (jwk instanceof OctetKeyPair okp) {
                keys.add(Ed25519Keys.toPublicKey(okp.getX().decode()));
            }
        }
        return keys;
    }
}
