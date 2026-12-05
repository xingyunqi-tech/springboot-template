package tech.xingyunqi.template.platform.mail;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import tech.xingyunqi.template.platform.observability.Masking;

/** 渲染并经 SMTP 发送；未配置 {@code MAIL_HOST} 时只记录日志。 */
public final class Mailer {

    private static final Logger LOG = LoggerFactory.getLogger(Mailer.class);

    private final MailRenderer renderer;
    private final @Nullable JavaMailSender sender;
    private final @Nullable String from;

    public Mailer(MailRenderer renderer, @Nullable JavaMailSender sender, @Nullable String from) {
        this.renderer = renderer;
        this.sender = sender;
        this.from = from;
    }

    public void send(MailMessage message) {
        RenderedMail mail = renderer.render(message);
        if (sender == null) {
            LOG.info("Mail {} to {} not sent: MAIL_HOST is not set", message.template(), Masking.email(message.to()));
            return;
        }
        try {
            MimeMessage mime = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mime, "UTF-8");
            if (from != null && !from.isBlank()) {
                helper.setFrom(from);
            }
            helper.setTo(message.to());
            helper.setSubject(mail.subject());
            helper.setText(mail.html(), true);
            sender.send(mime);
        } catch (MessagingException e) {
            throw new IllegalStateException("Failed to build mail " + message.template(), e);
        }
    }
}
