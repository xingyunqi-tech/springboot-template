package tech.xingyunqi.template.sessions;

import java.util.Optional;
import java.util.UUID;

/** 刷新时读取用户当前状态；由用户模块实现，未删除的用户才返回。 */
public interface SessionUsers {

    Optional<SessionUser> find(UUID userId);
}
