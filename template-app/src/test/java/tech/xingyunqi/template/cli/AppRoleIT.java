package tech.xingyunqi.template.cli;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import tech.xingyunqi.template.TemplateApplication;
import tech.xingyunqi.template.platform.security.password.PasswordHashing;
import tech.xingyunqi.template.support.TestInfrastructure;

@ResourceLock(TestInfrastructure.SPRING_BOOT_LOGGING)
class AppRoleIT {

    @ParameterizedTest
    @ValueSource(strings = {"worker", "migrate", "seed"})
    void startsNonApiRolesWithoutWebServer(String role) {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(TemplateApplication.class)
                .properties(AppRole.PROPERTY + "=" + role)
                .run()) {
            assertThat(context).isNotInstanceOf(WebServerApplicationContext.class);
            assertThat(context.getBeansOfType(PasswordHashing.class)).hasSize(1);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"api", "worker"})
    void leavesEmptyDatabaseUnmigratedOutsideMigrateRole(String role) {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(TemplateApplication.class)
                .properties(AppRole.PROPERTY + "=" + role, "test.database=empty", "server.port=0")
                .run()) {
            assertThat(context.getBean(JdbcTemplate.class)
                            .queryForObject(
                                    "SELECT count(*) FROM pg_tables WHERE schemaname NOT IN ('pg_catalog', 'information_schema')",
                                    Integer.class))
                    .isZero();
        }
    }
}
