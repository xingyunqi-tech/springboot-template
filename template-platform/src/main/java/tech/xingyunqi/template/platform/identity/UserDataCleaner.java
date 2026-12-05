package tech.xingyunqi.template.platform.identity;

import java.util.UUID;

/** 按用户 id 清理本服务数据；签发服务的用户清理任务与验证服务的 {@code user.deleted} 处理器都调用全部实现。 */
public interface UserDataCleaner {

    /** 重复调用须无副作用。 */
    void deleteUserData(UUID userId);
}
