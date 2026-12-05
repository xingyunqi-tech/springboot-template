package tech.xingyunqi.template.platform.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.JWSVerifier;
import com.nimbusds.jose.jca.JCAContext;
import com.nimbusds.jose.proc.JWSVerifierFactory;
import com.nimbusds.jose.util.Base64URL;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

/** 用 JDK {@code Signature("Ed25519")} 实现的 Nimbus 签名器、验签器与验签器工厂。 */
public final class EdDsa {

    public static final JWSAlgorithm ED25519 = JWSAlgorithm.parse("Ed25519");

    private EdDsa() {}

    public static Set<JWSAlgorithm> algorithms(Collection<String> names) {
        return names.stream().map(JWSAlgorithm::parse).collect(Collectors.toUnmodifiableSet());
    }

    public static final class Signer implements JWSSigner {

        private final PrivateKey key;
        private final JCAContext context = new JCAContext();

        public Signer(PrivateKey key) {
            this.key = key;
        }

        @Override
        public Base64URL sign(JWSHeader header, byte[] signingInput) throws JOSEException {
            if (!JWSAlgorithm.EdDSA.equals(header.getAlgorithm()) && !ED25519.equals(header.getAlgorithm())) {
                throw new JOSEException("Unsupported JWS algorithm " + header.getAlgorithm());
            }
            try {
                Signature signature = Signature.getInstance(Ed25519Keys.ALGORITHM);
                signature.initSign(key);
                signature.update(signingInput);
                return Base64URL.encode(signature.sign());
            } catch (GeneralSecurityException e) {
                throw new JOSEException("Ed25519 signing failed", e);
            }
        }

        @Override
        public Set<JWSAlgorithm> supportedJWSAlgorithms() {
            return Set.of(JWSAlgorithm.EdDSA, ED25519);
        }

        @Override
        public JCAContext getJCAContext() {
            return context;
        }
    }

    public static final class Verifier implements JWSVerifier {

        private final PublicKey key;
        private final Set<JWSAlgorithm> accepted;
        private final JCAContext context = new JCAContext();

        public Verifier(PublicKey key, Set<JWSAlgorithm> accepted) {
            this.key = key;
            this.accepted = Set.copyOf(accepted);
        }

        @Override
        public boolean verify(JWSHeader header, byte[] signingInput, Base64URL signature) throws JOSEException {
            Set<String> critical = header.getCriticalParams();
            if (!accepted.contains(header.getAlgorithm()) || (critical != null && !critical.isEmpty())) {
                return false;
            }
            try {
                Signature verifier = Signature.getInstance(Ed25519Keys.ALGORITHM);
                verifier.initVerify(key);
                verifier.update(signingInput);
                return verifier.verify(signature.decode());
            } catch (GeneralSecurityException e) {
                return false;
            }
        }

        @Override
        public Set<JWSAlgorithm> supportedJWSAlgorithms() {
            return accepted;
        }

        @Override
        public JCAContext getJCAContext() {
            return context;
        }
    }

    public static final class VerifierFactory implements JWSVerifierFactory {

        private final Set<JWSAlgorithm> accepted;
        private final JCAContext context = new JCAContext();

        public VerifierFactory(Set<JWSAlgorithm> accepted) {
            this.accepted = Set.copyOf(accepted);
        }

        @Override
        public JWSVerifier createJWSVerifier(JWSHeader header, Key key) throws JOSEException {
            if (!accepted.contains(header.getAlgorithm())
                    || !(key instanceof PublicKey publicKey)
                    || !Ed25519Keys.ALGORITHM.equals(normalized(publicKey.getAlgorithm()))) {
                throw new JOSEException("Unsupported JWS algorithm or key");
            }
            return new Verifier(publicKey, accepted);
        }

        private static String normalized(String algorithm) {
            return algorithm.equals("EdDSA") ? Ed25519Keys.ALGORITHM : algorithm;
        }

        @Override
        public Set<JWSAlgorithm> supportedJWSAlgorithms() {
            return accepted;
        }

        @Override
        public JCAContext getJCAContext() {
            return context;
        }
    }
}
