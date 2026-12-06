package tech.xingyunqi.template.users;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.jobrunr.jobs.annotations.Job;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.identity.UserDataCleaner;
import tech.xingyunqi.template.users.persistence.UserRepository;

/** 清理已软删除用户的数据：调用各 {@link UserDataCleaner}，再置空个人信息、写 {@code purged_at} 并发布 {@code user.deleted}；可重复执行。 */
@Component
@ConditionalOnText("app.auth.signing-key")
public class UserPurgeJob {

    private final UserRepository users;
    private final ObjectProvider<UserDataCleaner> cleaners;
    private final UserDeletedPublisher publisher;
    private final Clock clock;

    UserPurgeJob(
            UserRepository users,
            ObjectProvider<UserDataCleaner> cleaners,
            UserDeletedPublisher publisher,
            Clock clock) {
        this.users = users;
        this.cleaners = cleaners;
        this.publisher = publisher;
        this.clock = clock;
    }

    @Job(name = "purge user %0")
    public void purge(UUID userId) {
        if (!users.isPendingPurge(userId)) {
            return;
        }
        List<UserDataCleaner> all = cleaners.orderedStream().toList();
        for (UserDataCleaner cleaner : all) {
            cleaner.deleteUserData(userId);
        }
        if (users.markPurged(userId, clock.instant().truncatedTo(ChronoUnit.MICROS)) > 0) {
            publisher.publish(userId);
        }
    }
}
