package tech.xingyunqi.template.jobs;

import org.jobrunr.scheduling.JobScheduler;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnBooleanProperty("jobrunr.background-job-server.enabled")
class RecurringTaskRegistrar {

    private final JobScheduler scheduler;
    private final ObjectProvider<RecurringTask> tasks;

    RecurringTaskRegistrar(JobScheduler scheduler, ObjectProvider<RecurringTask> tasks) {
        this.scheduler = scheduler;
        this.tasks = tasks;
    }

    @EventListener(ApplicationReadyEvent.class)
    void register() {
        tasks.orderedStream().forEach(task -> scheduler.scheduleRecurrently(task.id(), task.cron(), task.job()));
    }
}
