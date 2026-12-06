package tech.xingyunqi.template.users;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.sessions.SessionUser;
import tech.xingyunqi.template.sessions.SessionUsers;
import tech.xingyunqi.template.users.persistence.UserRepository;

@Component
@ConditionalOnText("app.auth.signing-key")
class SessionUserLookup implements SessionUsers {

    private final UserRepository users;

    SessionUserLookup(UserRepository users) {
        this.users = users;
    }

    @Override
    public Optional<SessionUser> find(UUID userId) {
        return users.findByIdAndDeletedAtIsNull(userId).map(UserViews::account).map(UserAccount::sessionUser);
    }
}
