package tech.xingyunqi.template.auth.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.security.PermitAll;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tech.xingyunqi.template.auth.provider.AuthProvider;
import tech.xingyunqi.template.auth.provider.ProviderAuthService;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.ratelimit.RateLimit;
import tech.xingyunqi.template.sessions.web.Clients;

/** 约定 §11.1 第三方登录。 */
@RestController
@RequestMapping("/auth/providers")
@Tag(name = "auth")
@ConditionalOnText("app.auth.signing-key")
public class ProviderAuthController {

    public record ProviderResponse(String id) {}

    public record LoginWithProviderRequest(@NotBlank String code) {}

    private final ProviderAuthService providers;
    private final Clients clients;

    public ProviderAuthController(ProviderAuthService providers, Clients clients) {
        this.providers = providers;
        this.clients = clients;
    }

    @PermitAll
    @Operation(operationId = "listAuthProviders")
    @GetMapping
    public List<ProviderResponse> listAuthProviders() {
        return providers.enabled().stream()
                .map(AuthProvider::id)
                .map(ProviderResponse::new)
                .toList();
    }

    @PermitAll
    @RateLimit(rule = "auth-login")
    @Operation(operationId = "loginWithProvider")
    @PostMapping("/{provider}/login")
    public LoginResponse loginWithProvider(
            @PathVariable String provider,
            @Valid @RequestBody LoginWithProviderRequest body,
            HttpServletRequest request) {
        return LoginResponse.of(providers.login(provider, body.code(), clients.of(request)));
    }
}
