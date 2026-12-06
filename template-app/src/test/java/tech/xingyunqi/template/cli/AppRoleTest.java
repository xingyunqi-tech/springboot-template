package tech.xingyunqi.template.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.mock.env.MockEnvironment;

class AppRoleTest {

    @Test
    void defaultsToApi() {
        assertThat(AppRole.of(new MockEnvironment())).isEqualTo(AppRole.API);
        assertThat(AppRole.of(new MockEnvironment().withProperty(AppRole.PROPERTY, " ")))
                .isEqualTo(AppRole.API);
        assertThat(AppRole.of(new MockEnvironment().withProperty(AppRole.PROPERTY, " Worker ")))
                .isEqualTo(AppRole.WORKER);
    }

    @Test
    void rejectsUnknownRole() {
        assertThatThrownBy(() -> AppRole.of(new MockEnvironment().withProperty(AppRole.PROPERTY, "create-superuser")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("create-superuser");
    }

    @Test
    void runsNonApiRolesWithoutWebServer() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty(AppRole.PROPERTY, "worker")
                .withProperty("WORKER_DATABASE_POOL_SIZE", "4");
        new AppRole.EnvironmentProcessor().postProcessEnvironment(environment, new SpringApplication());
        assertThat(environment.getProperty("spring.main.web-application-type")).isEqualTo("none");
        assertThat(environment.getProperty("spring.main.keep-alive")).isEqualTo("true");
        assertThat(environment.getProperty("spring.datasource.hikari.maximum-pool-size"))
                .isEqualTo("4");
        MockEnvironment migrate = new MockEnvironment().withProperty(AppRole.PROPERTY, "migrate");
        new AppRole.EnvironmentProcessor().postProcessEnvironment(migrate, new SpringApplication());
        assertThat(migrate.getProperty("spring.main.web-application-type")).isEqualTo("none");
        assertThat(migrate.getProperty("spring.main.keep-alive")).isNull();
    }

    @Test
    void runsApiRoleWithWebServerAndWithoutMigrations() {
        MockEnvironment environment = new MockEnvironment();
        new AppRole.EnvironmentProcessor().postProcessEnvironment(environment, new SpringApplication());
        assertThat(environment.getProperty("spring.main.web-application-type")).isNull();
        assertThat(environment.getProperty("spring.flyway.enabled")).isNull();
    }

    @Test
    void enablesFlywayOnlyForMigrateRole() {
        for (AppRole role : AppRole.values()) {
            assertThat(role.overrides(new MockEnvironment()).get("spring.flyway.enabled"))
                    .isEqualTo(role == AppRole.MIGRATE ? "true" : null);
        }
    }

    @Test
    void includesIdentityMigrationsOnlyWithSigningKey() {
        assertThat(AppRole.migrationLocations(new MockEnvironment())).isEqualTo(AppRole.COMMON_MIGRATIONS);
        assertThat(AppRole.migrationLocations(new MockEnvironment().withProperty("app.auth.signing-key", " ")))
                .isEqualTo(AppRole.COMMON_MIGRATIONS);
        assertThat(AppRole.migrationLocations(new MockEnvironment().withProperty("app.auth.signing-key", "pem")))
                .isEqualTo(AppRole.COMMON_MIGRATIONS + "," + AppRole.IDENTITY_MIGRATIONS);
    }

    @Test
    void runsJobsInWorkerAndInNonProductionApiByDefault() {
        MockEnvironment development = new MockEnvironment();
        assertThat(AppRole.WORKER.runsJobs(development)).isTrue();
        assertThat(AppRole.API.runsJobs(development)).isTrue();
        assertThat(AppRole.MIGRATE.runsJobs(development)).isFalse();
        assertThat(AppRole.SEED.runsJobs(development)).isFalse();
        assertThat(AppRole.API.runsJobs(new MockEnvironment().withProperty("JOBS_IN_PROCESS", "false")))
                .isFalse();
        MockEnvironment production = new MockEnvironment().withProperty("app.env", "production");
        assertThat(AppRole.API.runsJobs(production)).isFalse();
        assertThat(AppRole.WORKER.runsJobs(production)).isTrue();
    }

    @Test
    void rejectsJobsInProcessInProduction() {
        MockEnvironment environment =
                new MockEnvironment().withProperty("app.env", "production").withProperty("JOBS_IN_PROCESS", "true");
        assertThatThrownBy(() -> AppRole.API.runsJobs(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JOBS_IN_PROCESS");
    }

    @Test
    void rejectsUnrecognizedJobsInProcessValue() {
        MockEnvironment environment = new MockEnvironment().withProperty("JOBS_IN_PROCESS", "yes");
        assertThatThrownBy(() -> AppRole.API.runsJobs(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JOBS_IN_PROCESS");
        assertThat(AppRole.API.runsJobs(new MockEnvironment().withProperty("JOBS_IN_PROCESS", "FALSE")))
                .isFalse();
    }

    @Test
    void createsJobTablesOnlyInMigrateRole() {
        MockEnvironment environment = new MockEnvironment();
        assertThat(AppRole.MIGRATE.overrides(environment)).containsEntry("jobrunr.database.skip-create", "false");
        assertThat(AppRole.API.overrides(environment)).doesNotContainKey("jobrunr.database.skip-create");
    }
}
