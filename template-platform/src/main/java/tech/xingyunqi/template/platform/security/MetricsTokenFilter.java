package tech.xingyunqi.template.platform.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;
import tech.xingyunqi.template.platform.error.ErrorCode;
import tech.xingyunqi.template.platform.web.ErrorWriter;

/** {@code /metrics} 比对 {@code METRICS_TOKEN}（Bearer）；未设置时不校验。 */
public final class MetricsTokenFilter extends OncePerRequestFilter {

    public static final String PATH = "/metrics";

    private final @Nullable String token;
    private final ErrorWriter errors;

    public MetricsTokenFilter(@Nullable String token, ErrorWriter errors) {
        this.token = token == null || token.isEmpty() ? null : token;
        this.errors = errors;
    }

    private static final UrlPathHelper PATHS = UrlPathHelper.defaultInstance;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return token == null || !isMetricsPath(request);
    }

    static boolean isMetricsPath(HttpServletRequest request) {
        String path = PATHS.getPathWithinApplication(request);
        while (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return PATH.equals(path);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String expected = "Bearer " + token;
        String actual = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (actual == null
                || !MessageDigest.isEqual(
                        expected.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8))) {
            response.setHeader(
                    HttpHeaders.WWW_AUTHENTICATE, actual == null ? "Bearer" : "Bearer error=\"invalid_token\"");
            errors.write(request, response, ErrorCode.UNAUTHORIZED);
            return;
        }
        chain.doFilter(request, response);
    }
}
