package tech.xingyunqi.template.mail;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.mail.MailMessage;

/** 邮件在事务提交后投递 JobRunr 任务发送；无事务时直接投递。只在签发角色装配，验证角色中依赖它的 bean 启动失败。 */
@Component
@ConditionalOnText("app.auth.signing-key")
public class MailOutbox {

    /** 待发送的邮件。 */
    public record MailRequested(MailMessage message) {}

    private final ApplicationEventPublisher events;

    public MailOutbox(ApplicationEventPublisher events) {
        this.events = events;
    }

    public void send(MailMessage message) {
        events.publishEvent(new MailRequested(message));
    }
}
