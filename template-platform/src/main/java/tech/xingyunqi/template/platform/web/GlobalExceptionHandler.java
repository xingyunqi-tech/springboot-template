package tech.xingyunqi.template.platform.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.util.StringUtils;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ConstraintRules;
import tech.xingyunqi.template.platform.error.ErrorCode;
import tech.xingyunqi.template.platform.error.FieldViolation;
import tech.xingyunqi.template.platform.error.ValidationException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.InvalidFormatException;
import tools.jackson.databind.exc.MismatchedInputException;

/** 约定 §2.2–§2.4 的异常到错误响应映射；401 / 403 交给 Spring Security 的入口与拒绝处理器。 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Map<Class<?>, String> TEMPORAL_FORMATS = Map.of(
            LocalDate.class, "date",
            Instant.class, "date-time",
            OffsetDateTime.class, "date-time",
            ZonedDateTime.class, "date-time");

    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final ErrorWriter errors;

    public GlobalExceptionHandler(ErrorWriter errors) {
        this.errors = errors;
    }

    @ExceptionHandler({AuthenticationException.class, AccessDeniedException.class})
    public void rethrowSecurity(RuntimeException error) {
        throw error;
    }

    @ExceptionHandler(AppException.class)
    public ResponseEntity<ApiErrorBody> app(HttpServletRequest request, AppException error) {
        return errors.entity(request, error);
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<ApiErrorBody> bind(HttpServletRequest request, BindException error) {
        String prefix =
                error instanceof MethodArgumentNotValidException invalid ? prefix(invalid.getParameter()) : "query.";
        List<FieldViolation> violations = new ArrayList<>();
        for (FieldError field : error.getFieldErrors()) {
            violations.add(fieldViolation(prefix, field));
        }
        return validation(request, violations);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiErrorBody> methodValidation(
            HttpServletRequest request, HandlerMethodValidationException error) {
        List<FieldViolation> violations = new ArrayList<>();
        for (ParameterValidationResult result : error.getParameterValidationResults()) {
            MethodParameter parameter = result.getMethodParameter();
            String prefix = prefix(parameter);
            if (result instanceof ParameterErrors parameterErrors) {
                for (FieldError field : parameterErrors.getFieldErrors()) {
                    violations.add(fieldViolation(prefix, field));
                }
                continue;
            }
            String name = prefix + parameterName(parameter);
            Integer index = result.getContainerIndex();
            if (index != null) {
                name += "[" + index + "]";
            }
            for (var resolvable : result.getResolvableErrors()) {
                ConstraintViolation<?> violation = result.unwrap(resolvable, ConstraintViolation.class);
                violations.add(ConstraintRules.violation(name, violation));
            }
        }
        return validation(request, violations);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorBody> notReadable(HttpServletRequest request, HttpMessageNotReadableException error) {
        if (causedBy(error, PayloadTooLargeException.class) != null) {
            return errors.entity(request, ErrorCode.PAYLOAD_TOO_LARGE, null, new HttpHeaders());
        }
        MismatchedInputException mismatch = causedBy(error, MismatchedInputException.class);
        if (mismatch != null) {
            return validation(request, List.of(mismatchViolation(jsonPath(mismatch), mismatch)));
        }
        return errors.entity(request, ErrorCode.MALFORMED_JSON, null, new HttpHeaders());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiErrorBody> typeMismatch(
            HttpServletRequest request, MethodArgumentTypeMismatchException error) {
        Class<?> required = error.getRequiredType();
        String rule = required != null && required.isEnum() ? "enum" : "type";
        return validation(request, List.of(FieldViolation.of(prefix(error.getParameter()) + error.getName(), rule)));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiErrorBody> missingParameter(
            HttpServletRequest request, MissingServletRequestParameterException error) {
        return validation(request, List.of(FieldViolation.of("query." + error.getParameterName(), "required")));
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ApiErrorBody> missingPart(
            HttpServletRequest request, MissingServletRequestPartException error) {
        return validation(request, List.of(FieldViolation.of(error.getRequestPartName(), "required")));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiErrorBody> methodNotAllowed(
            HttpServletRequest request, HttpRequestMethodNotSupportedException error) {
        HttpHeaders headers = new HttpHeaders();
        Set<HttpMethod> supported = error.getSupportedHttpMethods();
        if (supported != null) {
            headers.setAllow(supported);
        }
        return errors.entity(request, ErrorCode.METHOD_NOT_ALLOWED, null, headers);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiErrorBody> unsupportedMediaType(HttpServletRequest request) {
        return errors.entity(request, ErrorCode.UNSUPPORTED_MEDIA_TYPE, null, new HttpHeaders());
    }

    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public ResponseEntity<ApiErrorBody> notFound(HttpServletRequest request) {
        return errors.entity(request, ErrorCode.NOT_FOUND, null, new HttpHeaders());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiErrorBody> uploadTooLarge(HttpServletRequest request) {
        return errors.entity(request, ErrorCode.FILE_TOO_LARGE, null, new HttpHeaders());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorBody> unexpected(HttpServletRequest request, Exception error) {
        if (causedBy(error, PayloadTooLargeException.class) != null) {
            return errors.entity(request, ErrorCode.PAYLOAD_TOO_LARGE, null, new HttpHeaders());
        }
        if (error instanceof ErrorResponse response && response.getStatusCode().value() < 500) {
            return errors.entity(
                    request, ErrorCodes.forStatus(response.getStatusCode().value()), null, new HttpHeaders());
        }
        LOG.error("Unhandled exception on {} {}", request.getMethod(), request.getRequestURI(), error);
        return errors.entity(request, ErrorCode.INTERNAL_ERROR, null, new HttpHeaders());
    }

    private ResponseEntity<ApiErrorBody> validation(HttpServletRequest request, List<FieldViolation> violations) {
        return errors.entity(request, new ValidationException(violations));
    }

    static FieldViolation mismatchViolation(String field, MismatchedInputException mismatch) {
        Class<?> target = mismatch.getTargetType();
        if (mismatch instanceof InvalidFormatException invalid && target != null) {
            if (target.isEnum()) {
                return FieldViolation.of(field, "enum");
            }
            String format = TEMPORAL_FORMATS.get(target);
            if (format != null && invalid.getValue() instanceof String) {
                return new FieldViolation(field, "format", Map.of("format", format));
            }
        }
        return FieldViolation.of(field, "type");
    }

    static FieldViolation fieldViolation(String prefix, FieldError field) {
        String name = prefix + field.getField();
        if (field.isBindingFailure()) {
            return FieldViolation.of(name, "type");
        }
        if (field.contains(ConstraintViolation.class)) {
            return ConstraintRules.violation(name, field.unwrap(ConstraintViolation.class));
        }
        String code = field.getCode();
        return FieldViolation.of(name, code == null ? "invalid" : code);
    }

    static String prefix(MethodParameter parameter) {
        if (parameter.hasParameterAnnotation(PathVariable.class)) {
            return "path.";
        }
        if (parameter.hasParameterAnnotation(RequestBody.class)
                || parameter.hasParameterAnnotation(RequestPart.class)) {
            return "";
        }
        if (parameter.hasParameterAnnotation(RequestHeader.class)) {
            return "header.";
        }
        if (parameter.hasParameterAnnotation(CookieValue.class)) {
            return "cookie.";
        }
        return "query.";
    }

    static String parameterName(MethodParameter parameter) {
        PathVariable path = parameter.getParameterAnnotation(PathVariable.class);
        if (path != null && StringUtils.hasText(path.name())) {
            return path.name();
        }
        RequestParam param = parameter.getParameterAnnotation(RequestParam.class);
        if (param != null && StringUtils.hasText(param.name())) {
            return param.name();
        }
        RequestHeader header = parameter.getParameterAnnotation(RequestHeader.class);
        if (header != null && StringUtils.hasText(header.name())) {
            return header.name();
        }
        CookieValue cookie = parameter.getParameterAnnotation(CookieValue.class);
        if (cookie != null && StringUtils.hasText(cookie.name())) {
            return cookie.name();
        }
        String name = parameter.getParameterName();
        return name == null ? "arg" + parameter.getParameterIndex() : name;
    }

    static String jsonPath(JacksonException error) {
        StringBuilder path = new StringBuilder();
        for (JacksonException.Reference reference : error.getPath()) {
            String property = reference.getPropertyName();
            if (property != null) {
                if (!path.isEmpty()) {
                    path.append('.');
                }
                path.append(property);
            } else if (reference.getIndex() >= 0) {
                path.append('[').append(reference.getIndex()).append(']');
            }
        }
        return path.isEmpty() ? "body" : path.toString();
    }

    static <T extends Throwable> @Nullable T causedBy(Throwable error, Class<T> type) {
        for (Throwable current = error; current != null; current = current.getCause()) {
            if (type.isInstance(current)) {
                return type.cast(current);
            }
            if (current.getCause() == current) {
                break;
            }
        }
        return null;
    }
}
