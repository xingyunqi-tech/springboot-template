package tech.xingyunqi.template.cli;

import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.config.PlatformProperties;
import tech.xingyunqi.template.platform.json.Normalize;
import tech.xingyunqi.template.platform.security.Role;
import tech.xingyunqi.template.users.Passwords;
import tech.xingyunqi.template.users.UserAdminService;

/**
 * {@code APP_ROLE=seed}（方案 §6.3）：非生产创建 {@value #ADMIN_EMAIL} 与 {@value #USER_EMAIL}（密码
 * {@value #DEFAULT_PASSWORD}）；生产仅在设置了 {@code SEED_ADMIN_EMAIL} 与 {@code SEED_ADMIN_PASSWORD} 且没有可用 admin 时创建该
 * admin。已存在的账号不修改。
 */
@Component
@ConditionalOnProperty(name = AppRole.PROPERTY, havingValue = "seed")
@ConditionalOnText("app.auth.signing-key")
@EnableConfigurationProperties(SeedProperties.class)
class Seeder implements ApplicationRunner {

    static final String ADMIN_EMAIL = "admin@example.com";
    static final String USER_EMAIL = "user@example.com";
    static final String DEFAULT_PASSWORD = "Secret00";
    private static final Logger LOG = LoggerFactory.getLogger(Seeder.class);

    private final UserAdminService users;
    private final PlatformProperties platform;
    private final SeedProperties properties;

    Seeder(UserAdminService users, PlatformProperties platform, SeedProperties properties) {
        this.users = users;
        this.platform = platform;
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!platform.production()) {
            create(ADMIN_EMAIL, DEFAULT_PASSWORD, Set.of(Role.ADMIN));
            create(USER_EMAIL, DEFAULT_PASSWORD, Set.of());
            return;
        }
        String email = Normalize.email(properties.adminEmail());
        String password = properties.adminPassword();
        if (!StringUtils.hasText(email) || !StringUtils.hasText(password)) {
            LOG.info("SEED_ADMIN_EMAIL or SEED_ADMIN_PASSWORD is not set, skipping seed");
            return;
        }
        int length = password.codePointCount(0, password.length());
        if (length < Passwords.MIN || length > Passwords.MAX) {
            throw new IllegalStateException(
                    "SEED_ADMIN_PASSWORD must be " + Passwords.MIN + "-" + Passwords.MAX + " characters");
        }
        if (users.hasActiveAdmin()) {
            LOG.info("An active admin exists, skipping seed");
            return;
        }
        create(email, password, Set.of(Role.ADMIN));
    }

    private void create(String email, String password, Set<Role> roles) {
        if (users.seed(email, password, roles)) {
            LOG.info("Seeded {}", email);
        } else {
            LOG.warn("{} already exists, leaving it unchanged", email);
        }
    }
}
