package tech.xingyunqi.template.platform.web;

import jakarta.servlet.http.HttpServletRequest;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import tech.xingyunqi.template.platform.Ids;

/** 约定 §6 {@code X-Request-Id}。 */
public final class RequestIds {

    public static final String HEADER = "X-Request-Id";
    public static final String ATTRIBUTE = RequestIds.class.getName();
    public static final String MDC_KEY = "request_id";

    private static final Pattern VALID = Pattern.compile("^[A-Za-z0-9._:-]{1,128}$");

    private RequestIds() {}

    public static String resolve(@Nullable String incoming) {
        return incoming != null && VALID.matcher(incoming).matches()
                ? incoming
                : Ids.uuidV7().toString();
    }

    public static String current(HttpServletRequest request) {
        Object id = request.getAttribute(ATTRIBUTE);
        if (id instanceof String value) {
            return value;
        }
        String generated = resolve(request.getHeader(HEADER));
        request.setAttribute(ATTRIBUTE, generated);
        return generated;
    }
}
