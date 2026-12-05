package tech.xingyunqi.template.platform.mail;

import static org.assertj.core.api.Assertions.assertThat;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.mail.internet.MimeMessage;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.mail.javamail.JavaMailSenderImpl;

class MailerIT {

    private final GreenMail greenMail = new GreenMail(ServerSetupTest.SMTP.dynamicPort());
    private final StaticMessageSource messages = new StaticMessageSource();

    @BeforeEach
    void start() {
        greenMail.start();
        messages.addMessage("mail.welcome.subject", Locale.ENGLISH, "Welcome");
        messages.addMessage("mail.welcome.greeting", Locale.ENGLISH, "Hi {0}");
        messages.addMessage("mail.welcome.subject", Locale.CHINESE, "欢迎");
        messages.addMessage("mail.welcome.greeting", Locale.CHINESE, "你好 {0}");
    }

    @AfterEach
    void stop() {
        greenMail.stop();
    }

    private JavaMailSenderImpl sender() {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost("127.0.0.1");
        sender.setPort(greenMail.getSmtp().getPort());
        sender.setDefaultEncoding("UTF-8");
        return sender;
    }

    @Test
    void rendersLocalizedTemplateAndSendsOverSmtp() throws Exception {
        Mailer mailer = new Mailer(new MailRenderer(messages), sender(), "Template <no-reply@example.com>");
        mailer.send(new MailMessage("welcome", "alice@example.com", Locale.CHINESE, Map.of("name", "Alice")));
        MimeMessage[] received = greenMail.getReceivedMessages();
        assertThat(received).hasSize(1);
        assertThat(received[0].getSubject()).isEqualTo("欢迎");
        assertThat(received[0].getFrom()[0].toString()).contains("no-reply@example.com");
        assertThat((String) received[0].getContent()).contains("你好 Alice");
    }

    @Test
    void usesTemplateNameWhenSubjectIsMissing() {
        StaticMessageSource bare = new StaticMessageSource();
        bare.addMessage("mail.welcome.greeting", Locale.ENGLISH, "Hi {0}");
        RenderedMail mail = new MailRenderer(bare)
                .render(new MailMessage("welcome", "bob@example.com", Locale.ENGLISH, Map.of("name", "Bob")));
        assertThat(mail.subject()).isEqualTo("welcome");
        assertThat(mail.html()).contains("Hi Bob");
    }

    @Test
    void onlyLogsWhenNoSenderIsConfigured() {
        Mailer mailer = new Mailer(new MailRenderer(messages), null, null);
        mailer.send(new MailMessage("welcome", "carol@example.com", Locale.ENGLISH, Map.of("name", "Carol")));
        assertThat(greenMail.getReceivedMessages()).isEmpty();
    }

    @Test
    void sendsWithSessionDefaultSenderWhenFromIsBlank() {
        Mailer mailer = new Mailer(new MailRenderer(messages), sender(), " ");
        mailer.send(new MailMessage("welcome", "dave@example.com", Locale.ENGLISH, Map.of("name", "Dave")));
        assertThat(greenMail.getReceivedMessages()).hasSize(1);
    }
}
