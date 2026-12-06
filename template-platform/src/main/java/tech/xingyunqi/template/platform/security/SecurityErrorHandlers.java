package tech.xingyunqi.template.platform.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collection;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.util.StringUtils;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;
import tech.xingyunqi.template.platform.web.ErrorWriter;

/** 约定 §2.2 的 401 / 403：{@code WWW-Authenticate}、过期为 {@code auth.tokenExpired}、吊销检查或 JWK 集不可用为 503。 */
public final class SecurityErrorHandlers implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final ErrorWriter errors;

    public SecurityErrorHandlers(ErrorWriter errors) {
        this.errors = errors;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException error)
            throws IOException {
        if (unavailable(error)) {
            errors.write(request, response, AppException.retryAfter(ErrorCode.SERVICE_UNAVAILABLE, 1));
            return;
        }
        boolean carriesToken = hasBearerToken(request);
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, carriesToken ? "Bearer error=\"invalid_token\"" : "Bearer");
        errors.write(request, response, expired(error) ? ErrorCode.AUTH_TOKEN_EXPIRED : ErrorCode.UNAUTHORIZED);
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException error)
            throws IOException {
        errors.write(request, response, ErrorCode.FORBIDDEN);
    }

    static boolean hasBearerToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        return StringUtils.hasText(header) && header.regionMatches(true, 0, "Bearer ", 0, 7);
    }

    static boolean expired(Throwable error) {
        for (Throwable current = error; current != null; current = current.getCause()) {
            if (current instanceof JwtValidationException validation) {
                Collection<OAuth2Error> errors = validation.getErrors();
                return !errors.isEmpty()
                        && errors.stream().allMatch(item -> TokenValidators.TOKEN_EXPIRED.equals(item.getErrorCode()));
            }
        }
        return false;
    }

    /** 吊销检查或 JWK 集不可用，应输出 503。 */
    static boolean unavailable(Throwable error) {
        return causedBy(error, RevocationCheckUnavailableException.class)
                || causedBy(error, KeySetUnavailableException.class);
    }

    static boolean causedBy(Throwable error, Class<? extends Throwable> type) {
        for (Throwable current = error; current != null; current = current.getCause()) {
            if (type.isInstance(current)) {
                return true;
            }
        }
        return false;
    }
}
