package tech.xingyunqi.template.platform.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.LocaleResolver;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;
import tech.xingyunqi.template.platform.error.FieldViolation;
import tech.xingyunqi.template.platform.error.ValidationException;
import tools.jackson.databind.json.JsonMapper;

/** 按约定 §2.2 / §2.3 生成错误响应；控制器异常处理与过滤器共用。 */
public final class ErrorWriter {

    private final MessageSource messages;
    private final LocaleResolver locales;
    private final JsonMapper json;

    public ErrorWriter(MessageSource messages, LocaleResolver locales, JsonMapper json) {
        this.messages = messages;
        this.locales = locales;
        this.json = json;
    }

    public ApiErrorBody body(HttpServletRequest request, ErrorCode code, @Nullable Object data) {
        Locale locale = locales.resolveLocale(request);
        return new ApiErrorBody(
                code.code(),
                Objects.requireNonNullElse(
                        messages.getMessage("error." + code.key(), null, code.key(), locale), code.key()),
                code.key(),
                data,
                RequestIds.current(request));
    }

    public ResponseEntity<ApiErrorBody> entity(HttpServletRequest request, AppException error) {
        Object data = error instanceof ValidationException validation
                ? validationData(request, validation.violations())
                : error.data();
        HttpHeaders headers = new HttpHeaders();
        Long retryAfter = error.retryAfterSeconds();
        if (retryAfter != null) {
            headers.set(HttpHeaders.RETRY_AFTER, Long.toString(retryAfter));
        }
        return entity(request, error.errorCode(), data, headers);
    }

    public ResponseEntity<ApiErrorBody> entity(
            HttpServletRequest request, ErrorCode code, @Nullable Object data, HttpHeaders headers) {
        HttpHeaders all = new HttpHeaders();
        all.putAll(headers);
        if (code.status() == HttpStatus.UNAUTHORIZED.value() && !all.containsHeader(HttpHeaders.WWW_AUTHENTICATE)) {
            all.set(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
        return ResponseEntity.status(code.status())
                .headers(all)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body(request, code, data));
    }

    public void write(HttpServletRequest request, HttpServletResponse response, AppException error) throws IOException {
        ResponseEntity<ApiErrorBody> entity = entity(request, error);
        response.setStatus(entity.getStatusCode().value());
        entity.getHeaders().forEach((name, values) -> {
            if (!response.containsHeader(name)) {
                values.forEach(value -> response.addHeader(name, value));
            }
        });
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        json.writeValue(response.getOutputStream(), entity.getBody());
    }

    public void write(HttpServletRequest request, HttpServletResponse response, ErrorCode code) throws IOException {
        write(request, response, new AppException(code));
    }

    public Map<String, Object> validationData(HttpServletRequest request, List<FieldViolation> violations) {
        Locale locale = locales.resolveLocale(request);
        List<Map<String, Object>> errors = new ArrayList<>();
        for (FieldViolation violation : violations) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("field", violation.field());
            item.put("rule", violation.rule());
            item.put("message", validationMessage(violation, locale));
            if (!violation.params().isEmpty()) {
                item.put("params", violation.params());
            }
            errors.add(item);
        }
        return Map.of("errors", errors);
    }

    String validationMessage(FieldViolation violation, Locale locale) {
        String template = messages.getMessage(
                "validation." + violation.rule(),
                null,
                messages.getMessage("validation.default", null, violation.rule(), locale),
                locale);
        String text = template == null ? violation.rule() : template;
        for (Map.Entry<String, Object> param : violation.params().entrySet()) {
            text = text.replace("{" + param.getKey() + "}", String.valueOf(param.getValue()));
        }
        return text;
    }
}
