package tech.xingyunqi.template.mail;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import tech.xingyunqi.template.jobs.Jobs;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.mail.MailMessage;
import tech.xingyunqi.template.platform.observability.Masking;

/** 事务提交后投递 {@link MailJob}。 */
@Component
@ConditionalOnText("app.auth.signing-key")
class MailDispatcher {

    private final Jobs jobs;
    private final MailJob mailJob;
    private final MailVariablesCipher cipher;

    MailDispatcher(Jobs jobs, MailJob mailJob, MailVariablesCipher cipher) {
        this.jobs = jobs;
        this.mailJob = mailJob;
        this.cipher = cipher;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void enqueue(MailOutbox.MailRequested event) {
        MailMessage message = event.message();
        String template = message.template();
        String to = message.to();
        String locale = message.locale().toLanguageTag();
        Map<String, String> variables = new LinkedHashMap<>();
        message.variables().forEach((key, value) -> variables.put(key, String.valueOf(value)));
        String sealed = cipher.seal(variables);
        jobs.enqueue("mail " + template + " to " + Masking.email(to), () -> mailJob.send(template, to, locale, sealed));
    }
}
