package tech.xingyunqi.template.auth.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.security.PermitAll;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tech.xingyunqi.template.auth.TokenService;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.security.AuthenticatedUser;
import tech.xingyunqi.template.platform.security.CurrentUser;
import tech.xingyunqi.template.sessions.web.Clients;

/** 约定 §11.1 刷新与登出；{@code auth-refresh} 限流按会话计数，在 service 内执行。 */
@RestController
@RequestMapping("/auth")
@Tag(name = "auth")
@ConditionalOnText("app.auth.signing-key")
public class TokenController {

    public record RefreshTokenRequest(@NotBlank String refreshToken) {}

    private final TokenService tokens;
    private final Clients clients;

    public TokenController(TokenService tokens, Clients clients) {
        this.tokens = tokens;
        this.clients = clients;
    }

    @PermitAll
    @Operation(operationId = "refreshToken")
    @PostMapping("/refresh")
    public LoginResponse refreshToken(@Valid @RequestBody RefreshTokenRequest body, HttpServletRequest request) {
        return LoginResponse.of(tokens.refresh(body.refreshToken(), clients.of(request)));
    }

    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "logout")
    @PostMapping("/logout")
    public void logout() {
        AuthenticatedUser user = CurrentUser.require();
        tokens.logout(user.id(), UUID.fromString(user.sessionId()));
    }
}
