package tech.xingyunqi.template.platform.security;

import jakarta.annotation.security.PermitAll;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tech.xingyunqi.template.platform.web.PlatformWeb;

/**
 * 标 {@link PermitAll} 的 handler 路由与文档路径；这些路由不解析 {@code Authorization}（约定 §5.1），另标 {@link OptionalAuthentication}
 * 的除外。根包下的 handler 必须标 {@link PermitAll} 或 {@link PreAuthorize}，否则首次使用时失败。
 */
public final class PublicEndpoints implements RequestMatcher {

    /** {@code /openapi.json} 与 Scalar {@code /docs}（约定 §1）。 */
    public static final List<String> DOCUMENTATION_PATHS =
            List.of("/openapi.json", "/openapi.json/**", "/docs", "/docs/**");

    private final RequestMappingHandlerMapping mappings;

    record Scan(List<RequestMatcher> ignoringToken, List<RequestMatcher> optional) {}

    private volatile @Nullable Scan scan;

    public PublicEndpoints(RequestMappingHandlerMapping mappings) {
        this.mappings = mappings;
    }

    /** 不解析令牌的路由。 */
    @Override
    public boolean matches(HttpServletRequest request) {
        return anyMatches(scan().ignoringToken(), request);
    }

    /** 标 {@link OptionalAuthentication} 的路由。 */
    public boolean optional(HttpServletRequest request) {
        return anyMatches(scan().optional(), request);
    }

    private static boolean anyMatches(List<RequestMatcher> matchers, HttpServletRequest request) {
        for (RequestMatcher matcher : matchers) {
            if (matcher.matches(request)) {
                return true;
            }
        }
        return false;
    }

    Scan scan() {
        Scan current = scan;
        if (current == null) {
            current = scan(mappings.getHandlerMethods());
            scan = current;
        }
        return current;
    }

    static Scan scan(Map<RequestMappingInfo, HandlerMethod> handlers) {
        List<RequestMatcher> matchers = new ArrayList<>();
        List<RequestMatcher> optional = new ArrayList<>();
        for (String path : DOCUMENTATION_PATHS) {
            matchers.add(PathPatternRequestMatcher.withDefaults().matcher(path));
        }
        List<String> unannotated = new ArrayList<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlers.entrySet()) {
            HandlerMethod handler = entry.getValue();
            boolean permitAll = annotated(handler, PermitAll.class);
            if (!permitAll) {
                if (PlatformWeb.inBasePackage(handler.getBeanType()) && !annotated(handler, PreAuthorize.class)) {
                    unannotated.add(handler.toString());
                }
                continue;
            }
            List<RequestMatcher> target = annotated(handler, OptionalAuthentication.class) ? optional : matchers;
            Set<RequestMethod> methods = entry.getKey().getMethodsCondition().getMethods();
            for (String pattern : entry.getKey().getPatternValues()) {
                if (methods.isEmpty()) {
                    target.add(PathPatternRequestMatcher.withDefaults().matcher(pattern));
                }
                for (RequestMethod method : methods) {
                    target.add(PathPatternRequestMatcher.withDefaults()
                            .matcher(HttpMethod.valueOf(method.name()), pattern));
                }
            }
        }
        if (!unannotated.isEmpty()) {
            throw new IllegalStateException(
                    "Handlers must be annotated with @PermitAll or @PreAuthorize: " + unannotated);
        }
        return new Scan(List.copyOf(matchers), List.copyOf(optional));
    }

    static boolean annotated(HandlerMethod handler, Class<? extends java.lang.annotation.Annotation> type) {
        return AnnotatedElementUtils.hasAnnotation(handler.getMethod(), type)
                || AnnotatedElementUtils.hasAnnotation(handler.getBeanType(), type);
    }
}
