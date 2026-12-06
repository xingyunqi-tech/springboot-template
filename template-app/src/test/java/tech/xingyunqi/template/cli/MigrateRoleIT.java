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

    static final List<String> COMMON = List.of("audit_logs", "files", "flyway_schema_history", "jobrunr_jobs", "todos");
    static final List<String> IDENTITY =
            List.of("one_time_tokens", "refresh_tokens", "sessions", "user_identities", "user_roles", "users");

    @Test
    void migratesCommonIdentityAndJobTablesIntoConfiguredSchema() {
        List<String> tables = migrate("DATABASE_SCHEMA=tenant");
        assertThat(tables)
                .allMatch(table -> table.startsWith("tenant."))
                .contains(prefixed("tenant.", COMMON))
                .contains(prefixed("tenant.", IDENTITY));
    }

    @Test
    void migratesOnlyCommonTablesWithoutSigningKey() {
        List<String> tables =
                migrate("test.signing-key=false", "AUTH_JWKS_URL=https://auth.test/.well-known/jwks.json");
        assertThat(tables)
                .allMatch(table -> table.startsWith("public."))
                .contains(prefixed("public.", COMMON))
                .doesNotContain(prefixed("public.", IDENTITY));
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

    static String[] prefixed(String prefix, List<String> tables) {
        return tables.stream().map(table -> prefix + table).toArray(String[]::new);
    }
}
