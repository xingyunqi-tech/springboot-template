package tech.xingyunqi.template.users;

import java.util.UUID;
import org.springframework.stereotype.Component;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;
import tech.xingyunqi.template.users.persistence.UserRepository;

/** 约定 §11.3 {@code role.lastAdmin}：调用方在同一事务内先调用本检查再修改，锁到事务结束。 */
@Component
@ConditionalOnText("app.auth.signing-key")
class LastAdminGuard {

    private final UserRepository users;

    LastAdminGuard(UserRepository users) {
        this.users = users;
    }

    /** 该用户是状态为 {@code active} 的 admin，且是最后一个时 409 {@code role.lastAdmin}。 */
    void ensureNotLastActiveAdmin(UUID userId) {
        users.lock("active-admins");
        if (users.countActiveAdmins() > 0 && users.countActiveAdminsExcept(userId) == 0) {
            throw new AppException(ErrorCode.ROLE_LAST_ADMIN);
        }
    }
}
