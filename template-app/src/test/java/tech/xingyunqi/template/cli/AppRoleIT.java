package tech.xingyunqi.template.cli;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import tech.xingyunqi.template.TemplateApplication;
import tech.xingyunqi.template.platform.security.password.PasswordHashing;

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
}
