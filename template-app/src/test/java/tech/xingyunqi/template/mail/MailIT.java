package tech.xingyunqi.template.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.GreenMailUtil;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.mail.internet.MimeMessage;
import java.time.Duration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tech.xingyunqi.template.support.Accounts;
import tech.xingyunqi.template.support.AppTest;

@AppTest
class MailIT {

    static final GreenMail SMTP = start();

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcTemplate jdbc;

    @DynamicPropertySource
    static void smtp(DynamicPropertyRegistry registry) {
        registry.add("app.mail.host", () -> "127.0.0.1");
        registry.add("app.mail.port", () -> SMTP.getSmtp().getPort());
        registry.add("app.mail.tls", () -> "none");
        registry.add("app.mail.from", () -> "noreply@example.com");
        registry.add("app.identity.frontend-url", () -> "https://app.example.com");
    }

    @AfterAll
    static void stop() {
        SMTP.stop();
    }

    @Test
    void sendsLocalizedVerificationMailThroughJobQueueAfterRegistration() throws Exception {
        String email = Accounts.uniqueEmail("mail");
        assertThat(mvc.post()
                        .uri("/api/v1/auth/email/register")
                        .header(HttpHeaders.ACCEPT_LANGUAGE, "en")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + Accounts.PASSWORD + "\"}"))
                .hasStatus(201);
        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() ->
                        assertThat(SMTP.getReceivedMessagesForDomain(email)).hasSize(1));
        MimeMessage message = SMTP.getReceivedMessagesForDomain(email)[0];
        assertThat(message.getSubject()).isEqualTo("Verify your email address");
        assertThat(GreenMailUtil.getBody(message)).contains("https://app.example.com/verify-email?token=");
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM jobrunr_jobs WHERE jobAsJson LIKE '%MailJob%'", Integer.class))
                .isPositive();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM jobrunr_jobs WHERE jobAsJson LIKE '%token=%'", Integer.class))
                .isZero();
    }

    private static GreenMail start() {
        GreenMail mail = new GreenMail(ServerSetupTest.SMTP.dynamicPort());
        mail.start();
        return mail;
    }
}
