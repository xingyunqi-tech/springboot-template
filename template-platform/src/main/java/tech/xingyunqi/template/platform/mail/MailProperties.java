package tech.xingyunqi.template.platform.mail;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code MAIL_HOST}、{@code MAIL_PORT}、{@code MAIL_USERNAME}、{@code MAIL_PASSWORD}、{@code MAIL_TLS}、{@code MAIL_FROM}。
 */
@ConfigurationProperties("app.mail")
public record MailProperties(
        @Nullable String host,
        @DefaultValue("587") int port,
        @Nullable String username,
        @Nullable String password,
        @DefaultValue("starttls") String tls,
        @Nullable String from) {

    public MailProperties {
        if (!tls.equals("starttls") && !tls.equals("ssl") && !tls.equals("none")) {
            throw new IllegalArgumentException("MAIL_TLS must be starttls, ssl or none; got \"" + tls + "\"");
        }
    }

    public boolean configured() {
        return host != null && !host.isEmpty();
    }
}
