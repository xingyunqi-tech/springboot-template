package tech.xingyunqi.template.integrations.alipay;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import tech.xingyunqi.template.integrations.http.OutboundHttp;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code alipay.system.oauth.token}：授权码换取 {@code user_id}（未返回时取 {@code open_id}），RSA2 签名请求并验证响应签名。授权码无效抛 422
 * {@code auth.providerCodeInvalid}，其他失败抛 502 {@code common.badGateway}。
 */
@Component
@EnableConfigurationProperties(AlipayProperties.class)
public class AlipayClient {

    static final Duration TIMEOUT = Duration.ofSeconds(10);
    static final String METHOD = "alipay.system.oauth.token";
    static final String RESPONSE = "alipay_system_oauth_token_response";
    static final String ERROR_RESPONSE = "error_response";
    private static final ZoneOffset BEIJING = ZoneOffset.ofHours(8);
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Logger LOG = LoggerFactory.getLogger(AlipayClient.class);

    private final AlipayProperties properties;
    private final JsonMapper mapper;
    private final Clock clock;
    private final OutboundHttp http = new OutboundHttp(TIMEOUT);

    public AlipayClient(AlipayProperties properties, JsonMapper mapper, Clock clock) {
        this.properties = properties;
        this.mapper = mapper;
        this.clock = clock;
    }

    public String userId(String authCode) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("app_id", Objects.requireNonNull(properties.appId()));
        params.put("method", METHOD);
        params.put("format", "JSON");
        params.put("charset", "utf-8");
        params.put("sign_type", "RSA2");
        params.put("timestamp", TIMESTAMP.format(clock.instant().atOffset(BEIJING)));
        params.put("version", "1.0");
        params.put("grant_type", "authorization_code");
        params.put("code", authCode);
        params.put("sign", sign(signString(params), Objects.requireNonNull(properties.privateKey())));
        String query = params.entrySet().stream()
                .map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
                .collect(Collectors.joining("&"));
        OutboundHttp.Response response;
        try {
            response = http.send(OutboundHttp.request(URI.create(properties.gateway() + "?" + query))
                    .GET());
        } catch (OutboundHttp.TransportException e) {
            LOG.error("Alipay request failed: {}", e.getMessage());
            throw OutboundHttp.badGateway();
        }
        if (!response.ok()) {
            LOG.error("Alipay HTTP {}", response.status());
            throw OutboundHttp.badGateway();
        }
        return parse(response.body());
    }

    String parse(String raw) {
        JsonNode body;
        try {
            body = mapper.readTree(raw);
        } catch (RuntimeException e) {
            LOG.error("Alipay response is not JSON");
            throw OutboundHttp.badGateway();
        }
        String field = body.has(RESPONSE) ? RESPONSE : ERROR_RESPONSE;
        String signature = text(body, "sign");
        String signed = signedContent(raw, field);
        if (signature == null
                || signed == null
                || !verify(signed, signature, Objects.requireNonNull(properties.publicKey()))) {
            LOG.error("Alipay response signature is missing or invalid");
            throw OutboundHttp.badGateway();
        }
        JsonNode content;
        try {
            content = mapper.readTree(signed);
        } catch (RuntimeException e) {
            LOG.error("Alipay signed content is not JSON");
            throw OutboundHttp.badGateway();
        }
        String subCode = text(content, "sub_code");
        if (subCode != null) {
            LOG.warn("Alipay {} failed: {} {}", METHOD, text(content, "code"), subCode);
            if (subCode.startsWith("isv.code-")) {
                throw new AppException(ErrorCode.AUTH_PROVIDER_CODE_INVALID);
            }
            throw OutboundHttp.badGateway();
        }
        String userId = text(content, "user_id");
        if (userId == null || userId.isEmpty()) {
            userId = text(content, "open_id");
        }
        if (userId == null || userId.isEmpty()) {
            LOG.error("Alipay {} response has neither user_id nor open_id", METHOD);
            throw OutboundHttp.badGateway();
        }
        return userId;
    }

    static String signString(Map<String, String> params) {
        return new TreeMap<>(params)
                .entrySet().stream()
                        .filter(e -> !e.getValue().isEmpty())
                        .map(e -> e.getKey() + "=" + e.getValue())
                        .collect(Collectors.joining("&"));
    }

    static String sign(String content, String privateKey) {
        try {
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(privateKey(privateKey));
            signature.update(content.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(signature.sign());
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("ALIPAY_PRIVATE_KEY is not a valid PKCS#8 RSA private key", e);
        }
    }

    static boolean verify(String content, String signature, String publicKey) {
        try {
            Signature verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(publicKey(publicKey));
            verifier.update(content.getBytes(StandardCharsets.UTF_8));
            return verifier.verify(Base64.getDecoder().decode(signature));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            LOG.error("Alipay signature verification failed: {}", e.getMessage());
            return false;
        }
    }

    /** 响应原文中 {@code field} 对应 JSON 值的原始文本（验签内容）。 */
    static @Nullable String signedContent(String raw, String field) {
        int key = raw.indexOf("\"" + field + "\"");
        if (key < 0) {
            return null;
        }
        int start = raw.indexOf('{', key + field.length() + 2);
        if (start < 0) {
            return null;
        }
        int depth = 0;
        boolean inString = false;
        for (int i = start; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (inString) {
                if (c == '\\') {
                    i++;
                } else if (c == '"') {
                    inString = false;
                }
            } else if (c == '"') {
                inString = true;
            } else if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return raw.substring(start, i + 1);
            }
        }
        return null;
    }

    static PrivateKey privateKey(String pem) throws GeneralSecurityException {
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der(pem)));
    }

    static PublicKey publicKey(String pem) throws GeneralSecurityException {
        return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der(pem)));
    }

    private static byte[] der(String pem) {
        return Base64.getDecoder()
                .decode(pem.replaceAll("-----(BEGIN|END) [A-Z ]+-----", "").replaceAll("\\s", ""));
    }

    private static @Nullable String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        return value.isString() ? value.asString() : value.toString();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
