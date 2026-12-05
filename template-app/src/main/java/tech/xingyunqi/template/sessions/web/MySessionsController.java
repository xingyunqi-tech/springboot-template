package tech.xingyunqi.template.sessions.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.security.AuthenticatedUser;
import tech.xingyunqi.template.platform.security.CurrentUser;
import tech.xingyunqi.template.sessions.SessionService;

/** 约定 §11.2 我的会话。 */
@RestController
@RequestMapping("/me/sessions")
@Tag(name = "me")
@ConditionalOnText("app.auth.signing-key")
public class MySessionsController {

    /** 约定 §11.4 {@code Session}。 */
    public record SessionResponse(
            UUID id,
            @Nullable String userAgent,
            @Nullable String ip,
            Instant createdAt,
            Instant lastActiveAt,
            boolean current) {}

    private final SessionService sessions;

    public MySessionsController(SessionService sessions) {
        this.sessions = sessions;
    }

    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "listMySessions")
    @GetMapping
    public List<SessionResponse> listMySessions() {
        AuthenticatedUser user = CurrentUser.require();
        String current = user.sessionId();
        return sessions.list(user.id()).stream()
                .map(session -> new SessionResponse(
                        session.id(),
                        session.userAgent(),
                        session.ip(),
                        session.createdAt(),
                        session.lastActiveAt(),
                        session.id().toString().equals(current)))
                .toList();
    }

    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "revokeMySession")
    @DeleteMapping("/{id}")
    public void revokeMySession(@PathVariable UUID id) {
        sessions.revoke(CurrentUser.require().id(), id);
    }

    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "revokeOtherSessions")
    @PostMapping("/revoke-others")
    public void revokeOtherSessions() {
        AuthenticatedUser user = CurrentUser.require();
        sessions.revokeOthers(user.id(), UUID.fromString(user.sessionId()));
    }
}
