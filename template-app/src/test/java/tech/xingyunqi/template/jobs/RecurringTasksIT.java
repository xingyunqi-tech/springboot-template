package tech.xingyunqi.template.jobs;

import static org.assertj.core.api.Assertions.assertThat;

import org.jobrunr.jobs.RecurringJob;
import org.jobrunr.storage.StorageProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tech.xingyunqi.template.support.AppTest;

@AppTest
class RecurringTasksIT {

    @Autowired
    StorageProvider storage;

    @Test
    void registersCleanupTasksWhenJobsRunInProcess() {
        assertThat(storage.getRecurringJobs())
                .extracting(RecurringJob::getId)
                .contains("sessions-cleanup", "one-time-tokens-cleanup", "users-purge-pending");
    }
}
