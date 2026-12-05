package tech.xingyunqi.template.platform.config;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** 约定 §9 {@code DATABASE_URL}（libpq URI）转为 JDBC URL 与凭据；主机列表与查询参数原样保留。 */
public record DatabaseUrl(
        String jdbcUrl, @Nullable String username, @Nullable String password) {

    private static final List<String> SCHEMES = List.of("postgresql://", "postgres://");

    public static DatabaseUrl parse(String url) {
        String text = url.strip();
        String rest = null;
        for (String scheme : SCHEMES) {
            if (text.regionMatches(true, 0, scheme, 0, scheme.length())) {
                rest = text.substring(scheme.length());
                break;
            }
        }
        if (rest == null) {
            throw new IllegalArgumentException("DATABASE_URL must start with postgresql://");
        }
        String query = null;
        int question = rest.indexOf('?');
        if (question >= 0) {
            query = rest.substring(question + 1);
            rest = rest.substring(0, question);
        }
        int slash = rest.indexOf('/');
        String authority = slash < 0 ? rest : rest.substring(0, slash);
        String database = slash < 0 ? "" : rest.substring(slash + 1);
        String username = null;
        String password = null;
        int at = authority.lastIndexOf('@');
        if (at >= 0) {
            String userInfo = authority.substring(0, at);
            authority = authority.substring(at + 1);
            int colon = userInfo.indexOf(':');
            username = decode(colon < 0 ? userInfo : userInfo.substring(0, colon));
            password = colon < 0 ? null : decode(userInfo.substring(colon + 1));
        }
        StringBuilder jdbc = new StringBuilder("jdbc:postgresql://")
                .append(hosts(authority))
                .append('/')
                .append(database);
        if (query != null && !query.isEmpty()) {
            jdbc.append('?').append(query);
        }
        return new DatabaseUrl(jdbc.toString(), emptyToNull(username), password);
    }

    private static String hosts(String authority) {
        if (authority.isEmpty()) {
            return "";
        }
        List<String> hosts = new ArrayList<>();
        for (String host : authority.split(",", -1)) {
            if (host.isEmpty()) {
                throw new IllegalArgumentException("DATABASE_URL has an empty host");
            }
            hosts.add(decode(host));
        }
        return String.join(",", hosts);
    }

    private static @Nullable String emptyToNull(@Nullable String text) {
        return text == null || text.isEmpty() ? null : text;
    }

    private static String decode(String text) {
        return URLDecoder.decode(text.replace("+", "%2B"), StandardCharsets.UTF_8);
    }
}
