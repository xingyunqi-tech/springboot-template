package tech.xingyunqi.template.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import tech.xingyunqi.template.TemplateApplication;
import tech.xingyunqi.template.support.TestInfrastructure;

@ResourceLock(TestInfrastructure.SPRING_BOOT_LOGGING)
class MigrateRoleIT {

    @Test
    void migratesCommonIdentityAndJobTablesIntoConfiguredSchema() {
        List<String> tables = migrate("DATABASE_SCHEMA=tenant");
        assertThat(tables)
                .containsExactlyInAnyOrder(
                        "tenant.audit_logs",
                        "tenant.files",
                        "tenant.flyway_schema_history",
                        "tenant.jobrunr_jobs",
                        "tenant.one_time_tokens",
                        "tenant.refresh_tokens",
                        "tenant.sessions",
                        "tenant.user_identities",
                        "tenant.user_roles",
                        "tenant.users");
    }

    @Test
    void migratesOnlyCommonTablesWithoutSigningKey() {
        List<String> tables =
                migrate("test.signing-key=false", "AUTH_JWKS_URL=https://auth.test/.well-known/jwks.json");
        assertThat(tables)
                .containsExactlyInAnyOrder(
                        "public.audit_logs", "public.files", "public.flyway_schema_history", "public.jobrunr_jobs");
    }

    private static List<String> migrate(String... properties) {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(TemplateApplication.class)
                .properties(AppRole.PROPERTY + "=migrate", "test.database=empty")
                .properties(properties)
                .run()) {
            return context.getBean(JdbcTemplate.class)
                    .queryForList(
                            "SELECT schemaname || '.' || tablename FROM pg_tables"
                                    + " WHERE schemaname NOT IN ('pg_catalog', 'information_schema')"
                                    + " AND (tablename NOT LIKE 'jobrunr%' OR tablename = 'jobrunr_jobs')",
                            String.class);
        }
    }
}
