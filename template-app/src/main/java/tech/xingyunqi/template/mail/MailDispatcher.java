package tech.xingyunqi.template.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import tech.xingyunqi.template.platform.mail.Mailer;
import tech.xingyunqi.template.platform.observability.Masking;

@Component
class MailDispatcher {

    private static final Logger LOG = LoggerFactory.getLogger(MailDispatcher.class);

    private final Mailer mailer;

    MailDispatcher(Mailer mailer) {
        this.mailer = mailer;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void send(MailOutbox.MailRequested event) {
        try {
            mailer.send(event.message());
        } catch (RuntimeException e) {
            LOG.error(
                    "Mail {} to {} failed",
                    event.message().template(),
                    Masking.email(event.message().to()),
                    e);
        }
    }
}
