package tech.xingyunqi.template.platform.web;

import io.swagger.v3.oas.annotations.Hidden;
import jakarta.annotation.security.PermitAll;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tech.xingyunqi.template.platform.error.ErrorCode;

/** 容器转发到 {@code /error} 的错误（过滤器中未处理的异常等）同样输出约定 §2.2 错误响应。 */
@Hidden
@NoApiPrefix
@RestController
public class PlatformErrorController implements ErrorController {

    private final ErrorWriter errors;

    public PlatformErrorController(ErrorWriter errors) {
        this.errors = errors;
    }

    @PermitAll
    @RequestMapping("${server.error.path:/error}")
    public ResponseEntity<ApiErrorBody> error(HttpServletRequest request) {
        Object status = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        Object exception = request.getAttribute(RequestDispatcher.ERROR_EXCEPTION);
        ErrorCode code = exception instanceof Throwable error
                        && GlobalExceptionHandler.causedBy(error, PayloadTooLargeException.class) != null
                ? ErrorCode.PAYLOAD_TOO_LARGE
                : ErrorCodes.forStatus(status instanceof Integer value ? value : 500);
        return errors.entity(request, code, null, new HttpHeaders());
    }
}
