package tech.xingyunqi.template.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import tech.xingyunqi.template.TemplateApplication;
import tech.xingyunqi.template.platform.config.PlatformProperties;
import tech.xingyunqi.template.support.TestInfrastructure;
import tech.xingyunqi.template.users.UserAdminService;

@ResourceLock(TestInfrastructure.SPRING_BOOT_LOGGING)
class SeederIT {

    @Test
    void seedsDevelopmentAccountsOnceWithUserRole() {
        try (ConfigurableApplicationContext context = seed()) {
            JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
            context.getBean(Seeder.class).run(null);
            assertThat(roles(jdbc, Seeder.ADMIN_EMAIL)).containsExactly("admin", "user");
            assertThat(roles(jdbc, Seeder.USER_EMAIL)).containsExactly("user");
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM users WHERE email IN (?, ?)",
                            Integer.class,
                            Seeder.ADMIN_EMAIL,
                            Seeder.USER_EMAIL))
                    .isEqualTo(2);
        }
    }

    @Test
    void seedsProductionAdminOnlyWhenConfiguredAndNoActiveAdminExists() {
        try (ConfigurableApplicationContext context = seed()) {
            JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
            UserAdminService users = context.getBean(UserAdminService.class);
            production(users, new SeedProperties(null, "Owner-Pass-1")).run(null);
            assertThat(roles(jdbc, "owner@example.com")).isEmpty();

            jdbc.update("UPDATE users SET status = 'disabled' WHERE email = ?", Seeder.ADMIN_EMAIL);
            production(users, new SeedProperties("Owner@Example.com", "Owner-Pass-1"))
                    .run(null);
            assertThat(roles(jdbc, "owner@example.com")).containsExactly("admin", "user");

            production(users, new SeedProperties("second@example.com", "Owner-Pass-1"))
                    .run(null);
            assertThat(roles(jdbc, "second@example.com")).isEmpty();

            jdbc.update("UPDATE users SET status = 'disabled' WHERE email = ?", "owner@example.com");
            Seeder shortPassword = production(users, new SeedProperties("short@example.com", "short"));
            assertThatThrownBy(() -> shortPassword.run(null))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("SEED_ADMIN_PASSWORD");
        }
    }

    private static Seeder production(UserAdminService users, SeedProperties properties) {
        PlatformProperties platform = new PlatformProperties(
                "production", "zh", "template", "1MiB", List.of(), "0", null, null, "prometheus");
        return new Seeder(users, platform, properties);
    }

    private static ConfigurableApplicationContext seed() {
        return new SpringApplicationBuilder(TemplateApplication.class).run("--" + AppRole.PROPERTY + "=seed");
    }

    private static List<String> roles(JdbcTemplate jdbc, String email) {
        return jdbc.queryForList(
                "SELECT r.role FROM user_roles r JOIN users u ON u.id = r.user_id WHERE u.email = ? ORDER BY r.role",
                String.class,
                email);
    }
}
