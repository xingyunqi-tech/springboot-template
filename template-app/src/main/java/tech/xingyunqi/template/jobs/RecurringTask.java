package tech.xingyunqi.template.jobs;

import org.jobrunr.jobs.lambdas.JobLambda;

/** 由运行任务的进程（worker，或 {@code JOBS_IN_PROCESS} 的 api）启动时登记的定时任务；{@code cron} 为 5 段 UTC 表达式。 */
public record RecurringTask(String id, String cron, JobLambda job) {}
