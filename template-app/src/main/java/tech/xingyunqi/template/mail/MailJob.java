package tech.xingyunqi.template.mail;

import java.util.LinkedHashMap;
import java.util.Locale;
import org.jobrunr.jobs.annotations.Job;
import org.springframework.stereotype.Component;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.mail.MailMessage;
import tech.xingyunqi.template.platform.mail.Mailer;

/** JobRunr 任务：渲染并发送一封邮件。 */
@Component
@ConditionalOnText("app.auth.signing-key")
public class MailJob {

    private final Mailer mailer;
    private final MailVariablesCipher cipher;

    MailJob(Mailer mailer, MailVariablesCipher cipher) {
        this.mailer = mailer;
        this.cipher = cipher;
    }

    @Job(name = "mail %0")
    public void send(String template, String to, String locale, String sealedVariables) {
        mailer.send(new MailMessage(
                template, to, Locale.forLanguageTag(locale), new LinkedHashMap<>(cipher.open(sealedVariables))));
    }
}
