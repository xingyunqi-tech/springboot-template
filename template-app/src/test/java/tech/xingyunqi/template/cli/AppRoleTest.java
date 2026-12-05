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
    void leavesApiEnvironmentUntouched() {
        MockEnvironment environment = new MockEnvironment();
        new AppRole.EnvironmentProcessor().postProcessEnvironment(environment, new SpringApplication());
        assertThat(environment.getProperty("spring.main.web-application-type")).isNull();
    }
}
