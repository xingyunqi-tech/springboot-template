package tech.xingyunqi.template.auth.web;

import com.fasterxml.jackson.annotation.JsonValue;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.security.PermitAll;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tech.xingyunqi.template.auth.SmsAuthService;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.json.Normalize;
import tech.xingyunqi.template.platform.ratelimit.RateLimit;
import tech.xingyunqi.template.platform.security.CurrentUser;
import tech.xingyunqi.template.platform.security.OptionalAuthentication;
import tech.xingyunqi.template.sessions.web.Clients;
import tech.xingyunqi.template.verification.SmsScene;

/** 约定 §11.1 短信验证码与短信登录。 */
@RestController
@RequestMapping("/auth/sms")
@Tag(name = "auth")
@ConditionalOnText("app.auth.signing-key")
public class SmsAuthController {

    public enum Scene {
        LOGIN(SmsScene.LOGIN),
        BIND_PHONE(SmsScene.BIND_PHONE);

        private final SmsScene scene;

        Scene(SmsScene scene) {
            this.scene = scene;
        }

        @JsonValue
        public String code() {
            return scene.code();
        }
    }

    public record SendSmsCodeRequest(
            @NotBlank @Pattern(regexp = Normalize.E164) String phone,
            @NotNull Scene scene) {

        public SendSmsCodeRequest {
            phone = Normalize.phone(phone);
        }
    }

    public record LoginWithSmsRequest(
            @NotBlank @Pattern(regexp = Normalize.E164) String phone,
            @NotBlank String code) {

        public LoginWithSmsRequest {
            phone = Normalize.phone(phone);
        }
    }

    private final SmsAuthService sms;
    private final Clients clients;

    public SmsAuthController(SmsAuthService sms, Clients clients) {
        this.sms = sms;
        this.clients = clients;
    }

    /** {@code login} 公开，{@code bind_phone} 需要 JWT。 */
    @PermitAll
    @OptionalAuthentication
    @RateLimit(rule = "auth-sms")
    @Operation(operationId = "sendSmsCode")
    @PostMapping("/send")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void sendSmsCode(@Valid @RequestBody SendSmsCodeRequest body) {
        if (body.scene() == Scene.BIND_PHONE) {
            CurrentUser.require();
        }
        sms.send(body.phone(), body.scene().scene);
    }

    @PermitAll
    @RateLimit(rule = "auth-login")
    @Operation(operationId = "loginWithSms")
    @PostMapping("/login")
    public LoginResponse loginWithSms(@Valid @RequestBody LoginWithSmsRequest body, HttpServletRequest request) {
        return LoginResponse.of(sms.login(body.phone(), body.code(), clients.of(request)));
    }
}
