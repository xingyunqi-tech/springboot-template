package tech.xingyunqi.template.integrations.sms;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.xingyunqi.template.integrations.http.OutboundHttp;
import tech.xingyunqi.template.platform.observability.Masking;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 阿里云 Dysmsapi SendSms（2017-05-25，ACS3-HMAC-SHA256 签名），模板参数为 {@code {"code": ...}}。 */
final class AliyunSmsSender implements SmsSender {

    static final String API_VERSION = "2017-05-25";
    static final String ACTION = "SendSms";
    static final String ALGORITHM = "ACS3-HMAC-SHA256";
    static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final DateTimeFormatter ACS_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'");
    private static final Logger LOG = LoggerFactory.getLogger(AliyunSmsSender.class);

    private final SmsProperties properties;
    private final JsonMapper mapper;
    private final Clock clock;
    private final OutboundHttp http = new OutboundHttp(TIMEOUT);

    AliyunSmsSender(SmsProperties properties, JsonMapper mapper, Clock clock) {
        this.properties = properties;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Override
    public void sendCode(String phone, String code) {
        if (!properties.configured()) {
            LOG.error(
                    "SMS is not configured: set SMS_ACCESS_KEY_ID, SMS_ACCESS_KEY_SECRET, SMS_SIGN_NAME, SMS_TEMPLATE_CODE");
            throw OutboundHttp.badGateway();
        }
        Map<String, String> query = new LinkedHashMap<>();
        query.put("PhoneNumbers", phone);
        query.put("SignName", Objects.requireNonNull(properties.signName()));
        query.put("TemplateCode", Objects.requireNonNull(properties.templateCode()));
        query.put("TemplateParam", mapper.writeValueAsString(Map.of("code", code)));
        URI base = baseUri(properties.endpoint());
        String canonicalQuery = canonicalQuery(query);
        Map<String, String> headers = signedHeaders(
                Objects.requireNonNull(base.getRawAuthority()),
                canonicalQuery,
                Objects.requireNonNull(properties.accessKeyId()),
                Objects.requireNonNull(properties.accessKeySecret()),
                ACS_DATE.format(clock.instant().atOffset(ZoneOffset.UTC)),
                UUID.randomUUID().toString().replace("-", ""));
        HttpRequest.Builder request = OutboundHttp.request(URI.create(base + "/?" + canonicalQuery))
                .POST(HttpRequest.BodyPublishers.noBody());
        headers.forEach((name, value) -> {
            if (!"host".equals(name)) {
                request.header(name, value);
            }
        });
        OutboundHttp.Response response;
        try {
            response = http.send(request);
        } catch (OutboundHttp.TransportException e) {
            LOG.error("SMS request failed: {}", e.getMessage());
            throw OutboundHttp.badGateway();
        }
        JsonNode body;
        try {
            body = mapper.readTree(response.body());
        } catch (RuntimeException e) {
            LOG.error("SMS response is not JSON (HTTP {})", response.status());
            throw OutboundHttp.badGateway();
        }
        if (!response.ok() || !"OK".equals(text(body, "Code"))) {
            LOG.error("SMS send failed: HTTP {} {} - {}", response.status(), text(body, "Code"), text(body, "Message"));
            throw OutboundHttp.badGateway();
        }
        LOG.info("SMS sent to {}, BizId: {}", Masking.mask(phone), text(body, "BizId"));
    }

    static URI baseUri(String endpoint) {
        String trimmed = endpoint.endsWith("/") ? endpoint.substring(0, endpoint.length() - 1) : endpoint;
        return URI.create(trimmed.contains("://") ? trimmed : "https://" + trimmed);
    }

    /** 带签名的请求头（请求体为空）；键为小写。 */
    static Map<String, String> signedHeaders(
            String host, String canonicalQuery, String accessKeyId, String accessKeySecret, String date, String nonce) {
        Map<String, String> headers = new TreeMap<>();
        headers.put("host", host);
        headers.put("x-acs-action", ACTION);
        headers.put("x-acs-content-sha256", sha256Hex(new byte[0]));
        headers.put("x-acs-date", date);
        headers.put("x-acs-signature-nonce", nonce);
        headers.put("x-acs-version", API_VERSION);
        String canonicalHeaders = headers.entrySet().stream()
                .map(e -> e.getKey() + ":" + e.getValue().strip() + "\n")
                .collect(Collectors.joining());
        String signedNames = String.join(";", headers.keySet());
        String canonicalRequest = String.join(
                "\n", "POST", "/", canonicalQuery, canonicalHeaders, signedNames, headers.get("x-acs-content-sha256"));
        String stringToSign = ALGORITHM + "\n" + sha256Hex(canonicalRequest.getBytes(StandardCharsets.UTF_8));
        Map<String, String> result = new LinkedHashMap<>(headers);
        result.put("accept", "application/json");
        result.put(
                "authorization",
                ALGORITHM + " Credential=" + accessKeyId + ",SignedHeaders=" + signedNames + ",Signature="
                        + hmacSha256Hex(accessKeySecret, stringToSign));
        return result;
    }

    static String canonicalQuery(Map<String, String> query) {
        return new TreeMap<>(query)
                .entrySet().stream()
                        .map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
                        .collect(Collectors.joining("&"));
    }

    static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8)
                .replace("+", "%20")
                .replace("*", "%2A")
                .replace("%7E", "~");
    }

    private static String sha256Hex(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String hmacSha256Hex(String key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException(e);
        }
    }

    private static @Nullable String text(JsonNode body, String field) {
        JsonNode value = body.get(field);
        return value == null || value.isNull() ? null : value.isString() ? value.asString() : value.toString();
    }
}
