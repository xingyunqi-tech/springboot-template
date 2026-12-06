package tech.xingyunqi.template.users;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;
import tech.xingyunqi.template.sessions.SessionService;
import tech.xingyunqi.template.users.persistence.UserIdentityRepository;
import tech.xingyunqi.template.users.persistence.UserRepository;

/** 约定 §11.2–§11.3 注销：软删用户、删除第三方身份、吊销全部会话；提交后投递 {@link UserPurgeJob}。 */
@Service
@ConditionalOnText("app.auth.signing-key")
public class UserDeletion {

    /** 用户已软删除，等待清理。 */
    public record UserDeleted(UUID userId) {}

    private final UserRepository users;
    private final UserIdentityRepository identities;
    private final LastAdminGuard lastAdmin;
    private final SessionService sessions;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    UserDeletion(
            UserRepository users,
            UserIdentityRepository identities,
            LastAdminGuard lastAdmin,
            SessionService sessions,
            ApplicationEventPublisher events,
            Clock clock) {
        this.users = users;
        this.identities = identities;
        this.lastAdmin = lastAdmin;
        this.sessions = sessions;
        this.events = events;
        this.clock = clock;
    }

    /** 不存在时 404 {@code user.notFound}；最后一个可用 admin 时 409 {@code role.lastAdmin}。 */
    @Transactional
    public void delete(UUID userId) {
        lastAdmin.ensureNotLastActiveAdmin(userId);
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        if (users.softDelete(userId, now) == 0) {
            throw new AppException(ErrorCode.USER_NOT_FOUND);
        }
        identities.deleteByUserId(userId);
        sessions.revokeAll(userId);
        events.publishEvent(new UserDeleted(userId));
    }
}
