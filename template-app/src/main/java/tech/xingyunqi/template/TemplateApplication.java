package tech.xingyunqi.template;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;
import tech.xingyunqi.template.cli.AppRole;

@SpringBootApplication
public class TemplateApplication {

    public static void main(String[] args) {
        ConfigurableApplicationContext context = SpringApplication.run(TemplateApplication.class, args);
        if (AppRole.of(context.getEnvironment()).oneShot()) {
            System.exit(SpringApplication.exit(context));
        }
    }
}
