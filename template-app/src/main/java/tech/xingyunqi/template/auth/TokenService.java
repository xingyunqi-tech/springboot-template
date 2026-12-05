package tech.xingyunqi.template.auth;

import java.util.UUID;
import org.springframework.stereotype.Service;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.sessions.ClientInfo;
import tech.xingyunqi.template.sessions.IssuedTokens;
import tech.xingyunqi.template.sessions.SessionService;
import tech.xingyunqi.template.users.UserService;

/** 约定 §5.2 刷新与登出。 */
@Service
@ConditionalOnText("app.auth.signing-key")
public class TokenService {

    private final SessionService sessions;
    private final UserService users;

    TokenService(SessionService sessions, UserService users) {
        this.sessions = sessions;
        this.users = users;
    }

    public LoginResult refresh(String refreshToken, ClientInfo client) {
        IssuedTokens tokens = sessions.refresh(refreshToken, client);
        return new LoginResult(tokens, users.get(tokens.userId()));
    }

    public void logout(UUID userId, UUID sessionId) {
        sessions.revoke(userId, sessionId);
    }
}
