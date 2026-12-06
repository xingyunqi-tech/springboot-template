package tech.xingyunqi.template.auth.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.security.PermitAll;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.CodePointLength;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tech.xingyunqi.template.auth.EmailAuthService;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.json.Normalize;
import tech.xingyunqi.template.platform.ratelimit.RateLimit;
import tech.xingyunqi.template.platform.security.CurrentUser;
import tech.xingyunqi.template.sessions.web.Clients;
import tech.xingyunqi.template.users.Passwords;

/** 约定 §11.1 邮箱注册、登录、验证与找回密码。 */
@RestController
@RequestMapping("/auth")
@Tag(name = "auth")
@ConditionalOnText("app.auth.signing-key")
public class EmailAuthController {

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 254) String email,

            @NotNull @CodePointLength(min = Passwords.MIN, max = Passwords.MAX)
            String password,

            @Nullable @CodePointLength(max = 64) String displayName) {

        public RegisterRequest {
            email = Normalize.email(email);
        }
    }

    public record LoginRequest(
            @NotBlank @Email String email, @NotNull String password) {

        public LoginRequest {
            email = Normalize.email(email);
        }
    }

    public record VerifyEmailRequest(@NotBlank String token) {}

    public record ForgotPasswordRequest(@NotBlank @Email String email) {

        public ForgotPasswordRequest {
            email = Normalize.email(email);
        }
    }

    public record ResetPasswordRequest(
            @NotBlank String token,

            @NotNull @CodePointLength(min = Passwords.MIN, max = Passwords.MAX)
            String password) {}

    private final EmailAuthService auth;
    private final Clients clients;

    public EmailAuthController(EmailAuthService auth, Clients clients) {
        this.auth = auth;
        this.clients = clients;
    }

    @PermitAll
    @RateLimit(rule = "auth-register")
    @Operation(operationId = "registerWithEmail")
    @PostMapping("/email/register")
    @ResponseStatus(HttpStatus.CREATED)
    public LoginResponse registerWithEmail(@Valid @RequestBody RegisterRequest body, HttpServletRequest request) {
        return LoginResponse.of(auth.register(body.email(), body.password(), body.displayName(), clients.of(request)));
    }

    @PermitAll
    @RateLimit(rule = "auth-login")
    @Operation(operationId = "loginWithEmail")
    @PostMapping("/email/login")
    public LoginResponse loginWithEmail(@Valid @RequestBody LoginRequest body, HttpServletRequest request) {
        return LoginResponse.of(auth.login(body.email(), body.password(), clients.of(request)));
    }

    @PermitAll
    @Operation(operationId = "verifyEmail")
    @PostMapping("/email/verify")
    public void verifyEmail(@Valid @RequestBody VerifyEmailRequest body) {
        auth.verifyEmail(body.token());
    }

    @PreAuthorize("isAuthenticated()")
    @RateLimit(rule = "auth-mail", subject = RateLimit.Subject.USER)
    @Operation(operationId = "resendVerificationEmail")
    @PostMapping("/email/verify/resend")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void resendVerificationEmail() {
        auth.resendVerification(CurrentUser.require().id());
    }

    @PermitAll
    @RateLimit(rule = "auth-mail")
    @Operation(operationId = "forgotPassword")
    @PostMapping("/password/forgot")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void forgotPassword(@Valid @RequestBody ForgotPasswordRequest body) {
        auth.forgotPassword(body.email());
    }

    @PermitAll
    @Operation(operationId = "resetPassword")
    @PostMapping("/password/reset")
    public void resetPassword(@Valid @RequestBody ResetPasswordRequest body) {
        auth.resetPassword(body.token(), body.password());
    }
}
