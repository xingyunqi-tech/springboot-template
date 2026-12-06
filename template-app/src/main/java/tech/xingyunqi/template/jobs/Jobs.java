package tech.xingyunqi.template.jobs;

import java.util.UUID;
import org.jobrunr.jobs.lambdas.JobLambda;
import org.jobrunr.scheduling.JobScheduler;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** 投递 JobRunr 任务；投递失败记录错误并返回 false。 */
@Component
public class Jobs {

    private static final Logger LOG = LoggerFactory.getLogger(Jobs.class);

    private final JobScheduler scheduler;

    public Jobs(JobScheduler scheduler) {
        this.scheduler = scheduler;
    }

    /** 返回是否投递成功。 */
    public boolean enqueue(String description, JobLambda job) {
        return enqueue(description, null, job);
    }

    /** 同一 {@code id} 的任务只创建一次。 */
    public boolean enqueue(String description, @Nullable UUID id, JobLambda job) {
        try {
            if (id == null) {
                scheduler.enqueue(job);
            } else {
                scheduler.enqueue(id, job);
            }
            return true;
        } catch (RuntimeException e) {
            LOG.error("Enqueueing job {} failed", description, e);
            return false;
        }
    }
}
