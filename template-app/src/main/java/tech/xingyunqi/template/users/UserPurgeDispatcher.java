package tech.xingyunqi.template.users;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import tech.xingyunqi.template.jobs.Jobs;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.users.persistence.UserRepository;

/** 注销提交后投递 {@link UserPurgeJob}；投递失败由 {@link #enqueuePending()} 定时补投。 */
@Component
@ConditionalOnText("app.auth.signing-key")
public class UserPurgeDispatcher {

    static final Duration PENDING_AFTER = Duration.ofHours(1);
    static final int BATCH = 100;

    private final Jobs jobs;
    private final UserPurgeJob purgeJob;
    private final UserRepository users;
    private final Clock clock;

    UserPurgeDispatcher(Jobs jobs, UserPurgeJob purgeJob, UserRepository users, Clock clock) {
        this.jobs = jobs;
        this.purgeJob = purgeJob;
        this.users = users;
        this.clock = clock;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onDeleted(UserDeletion.UserDeleted event) {
        enqueue(event.userId());
    }

    /** 软删除超过 1 小时仍未清理的用户重新投递。 */
    public void enqueuePending() {
        users.findPendingPurge(clock.instant().minus(PENDING_AFTER), BATCH).forEach(this::enqueue);
    }

    private void enqueue(UUID userId) {
        jobs.enqueue("purge user " + userId, jobId(userId), () -> purgeJob.purge(userId));
    }

    static UUID jobId(UUID userId) {
        return UUID.nameUUIDFromBytes(("purge-user:" + userId).getBytes(StandardCharsets.UTF_8));
    }
}
