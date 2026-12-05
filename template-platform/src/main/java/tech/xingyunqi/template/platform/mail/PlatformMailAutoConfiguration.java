package tech.xingyunqi.template.platform.mail;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.util.StringUtils;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.config.PlatformAutoConfiguration;
import tech.xingyunqi.template.platform.config.PlatformProperties;

/**
 * {@code MAIL_*} 配置的 SMTP 发送；{@code MAIL_HOST} 未设置时 {@link Mailer} 只记录日志，生产环境要求 {@code MAIL_HOST} 与 {@code MAIL_FROM}。
 */
@AutoConfiguration(
        after = PlatformAutoConfiguration.class,
        beforeName = "org.springframework.boot.mail.autoconfigure.MailSenderAutoConfiguration")
@EnableConfigurationProperties(MailProperties.class)
public final class PlatformMailAutoConfiguration {

    @Bean
    @ConditionalOnText("app.mail.host")
    @ConditionalOnMissingBean
    JavaMailSender javaMailSender(MailProperties properties) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(Objects.requireNonNull(properties.host()));
        sender.setPort(properties.port());
        sender.setUsername(properties.username());
        sender.setPassword(properties.password());
        sender.setDefaultEncoding("UTF-8");
        Properties smtp = sender.getJavaMailProperties();
        boolean authenticated = StringUtils.hasText(properties.username());
        smtp.setProperty("mail.smtp.auth", Boolean.toString(authenticated));
        switch (properties.tls()) {
            case "ssl" -> smtp.setProperty("mail.smtp.ssl.enable", "true");
            case "starttls" -> {
                smtp.setProperty("mail.smtp.starttls.enable", "true");
                smtp.setProperty("mail.smtp.starttls.required", "true");
            }
            default -> {}
        }
        smtp.setProperty("mail.smtp.connectiontimeout", "10000");
        smtp.setProperty("mail.smtp.timeout", "10000");
        smtp.setProperty("mail.smtp.writetimeout", "10000");
        return sender;
    }

    @Bean
    @ConditionalOnMissingBean
    MailRenderer mailRenderer(MessageSource messageSource) {
        return new MailRenderer(messageSource);
    }

    @Bean
    @ConditionalOnMissingBean
    Mailer mailer(
            MailRenderer renderer,
            ObjectProvider<JavaMailSender> sender,
            MailProperties properties,
            PlatformProperties platform) {
        if (platform.production()) {
            List<String> missing = new ArrayList<>();
            if (!properties.configured()) {
                missing.add("MAIL_HOST");
            }
            if (!StringUtils.hasText(properties.from())) {
                missing.add("MAIL_FROM");
            }
            if (!missing.isEmpty()) {
                throw new IllegalStateException("APP_ENV=production requires " + String.join(", ", missing));
            }
        }
        return new Mailer(renderer, sender.getIfAvailable(), properties.from());
    }
}
