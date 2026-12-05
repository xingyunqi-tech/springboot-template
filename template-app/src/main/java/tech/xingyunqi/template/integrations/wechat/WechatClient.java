package tech.xingyunqi.template.integrations.wechat;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import tech.xingyunqi.template.integrations.http.OutboundHttp;
import tech.xingyunqi.template.kv.ExpiringStore;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;
import tech.xingyunqi.template.platform.redis.RedisKeys;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 微信服务端接口：小程序 jscode2session、APP OAuth、小程序 access_token（stable_token，缓存到过期前 5 分钟）与手机号。{@code code} 无效时抛 422
 * {@code auth.providerCodeInvalid}，其他失败抛 502 {@code common.badGateway}。
 */
@Component
@EnableConfigurationProperties(WechatProperties.class)
public class WechatClient {

    /** {@code unionId} 只在开放平台绑定后返回。 */
    public record WechatUser(String openId, @Nullable String unionId) {}

    static final Duration TIMEOUT = Duration.ofSeconds(10);
    static final Set<Integer> CODE_INVALID = Set.of(40029, 40163, 42003);
    static final Set<Integer> ACCESS_TOKEN_INVALID = Set.of(40001, 40014, 42001);
    private static final Logger LOG = LoggerFactory.getLogger(WechatClient.class);

    private final WechatProperties properties;
    private final ExpiringStore store;
    private final RedisKeys keys;
    private final JsonMapper mapper;
    private final OutboundHttp http = new OutboundHttp(TIMEOUT);

    public WechatClient(WechatProperties properties, ExpiringStore store, RedisKeys keys, JsonMapper mapper) {
        this.properties = properties;
        this.store = store;
        this.keys = keys;
        this.mapper = mapper;
    }

    public WechatUser miniAppLogin(String code) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("appid", Objects.requireNonNull(properties.miniAppId()));
        params.put("secret", Objects.requireNonNull(properties.miniAppSecret()));
        params.put("js_code", code);
        params.put("grant_type", "authorization_code");
        JsonNode data = checked(fetch("/sns/jscode2session", params, null), "jscode2session");
        return new WechatUser(required(data, "openid"), text(data, "unionid"));
    }

    public WechatUser appLogin(String code) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("appid", Objects.requireNonNull(properties.appId()));
        params.put("secret", Objects.requireNonNull(properties.appSecret()));
        params.put("code", code);
        params.put("grant_type", "authorization_code");
        JsonNode data = checked(fetch("/sns/oauth2/access_token", params, null), "oauth2/access_token");
        return new WechatUser(required(data, "openid"), text(data, "unionid"));
    }

    /** 手机号快速验证组件的 {@code code} 换取手机号（E.164）。 */
    public String phoneNumber(String code) {
        JsonNode data = callMiniAppApi("/wxa/business/getuserphonenumber", Map.of("code", code));
        JsonNode info = data.path("phone_info");
        String pure = text(info, "purePhoneNumber");
        String country = text(info, "countryCode");
        if (pure == null || pure.isEmpty()) {
            LOG.error("WeChat getuserphonenumber returned no phone_info");
            throw OutboundHttp.badGateway();
        }
        return "+" + (country == null || country.isEmpty() ? "86" : country) + pure;
    }

    private JsonNode callMiniAppApi(String path, Object body) {
        String token = accessToken(false);
        JsonNode data = fetch(path, Map.of("access_token", token), body);
        Integer errcode = errcode(data);
        if (errcode != null && ACCESS_TOKEN_INVALID.contains(errcode)) {
            store.delete(tokenKey());
            data = fetch(path, Map.of("access_token", accessToken(true)), body);
        }
        return checked(data, path);
    }

    private String accessToken(boolean forceRefresh) {
        if (!forceRefresh) {
            String cached = store.get(tokenKey()).orElse(null);
            if (cached != null) {
                return cached;
            }
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("grant_type", "client_credential");
        body.put("appid", Objects.requireNonNull(properties.miniAppId()));
        body.put("secret", Objects.requireNonNull(properties.miniAppSecret()));
        body.put("force_refresh", forceRefresh);
        JsonNode data = fetch("/cgi-bin/stable_token", Map.of(), body);
        Integer errcode = errcode(data);
        if (errcode != null && errcode != 0) {
            LOG.error("WeChat stable_token failed: {} - {}", errcode, text(data, "errmsg"));
            throw OutboundHttp.badGateway();
        }
        String token = required(data, "access_token");
        long expiresIn = data.path("expires_in").asLong(0);
        long ttl = expiresIn > 600 ? expiresIn - 300 : expiresIn / 2;
        if (ttl > 0) {
            store.set(tokenKey(), token, Duration.ofSeconds(ttl));
        }
        return token;
    }

    private String tokenKey() {
        return keys.key("wechat:mini_app:access_token");
    }

    private static JsonNode checked(JsonNode data, String label) {
        Integer errcode = errcode(data);
        if (errcode == null || errcode == 0) {
            return data;
        }
        LOG.warn("WeChat {} failed: {} - {}", label, errcode, text(data, "errmsg"));
        if (CODE_INVALID.contains(errcode)) {
            throw new AppException(ErrorCode.AUTH_PROVIDER_CODE_INVALID);
        }
        throw OutboundHttp.badGateway();
    }

    /** GET（{@code body} 为 null）或 JSON POST。 */
    private JsonNode fetch(String path, Map<String, String> params, @Nullable Object body) {
        String query = params.entrySet().stream()
                .map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
                .collect(Collectors.joining("&"));
        HttpRequest.Builder request =
                OutboundHttp.request(URI.create(properties.apiBase() + path + (query.isEmpty() ? "" : "?" + query)));
        if (body == null) {
            request.GET();
        } else {
            request.header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body), StandardCharsets.UTF_8));
        }
        OutboundHttp.Response response;
        try {
            response = http.send(request);
        } catch (OutboundHttp.TransportException e) {
            LOG.error("WeChat {} request failed: {}", path, e.getMessage());
            throw OutboundHttp.badGateway();
        }
        if (!response.ok()) {
            LOG.error("WeChat {} HTTP {}", path, response.status());
            throw OutboundHttp.badGateway();
        }
        try {
            JsonNode data = mapper.readTree(response.body());
            if (data.isObject()) {
                return data;
            }
        } catch (RuntimeException e) {
            LOG.debug("WeChat {} response is not JSON", path, e);
        }
        LOG.error("WeChat {} response is not a JSON object", path);
        throw OutboundHttp.badGateway();
    }

    private static String required(JsonNode data, String field) {
        String value = text(data, field);
        if (value == null || value.isEmpty()) {
            LOG.error("WeChat response has no {}", field);
            throw OutboundHttp.badGateway();
        }
        return value;
    }

    private static @Nullable Integer errcode(JsonNode data) {
        JsonNode value = data.get("errcode");
        return value != null && value.isNumber() ? value.asInt() : null;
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
