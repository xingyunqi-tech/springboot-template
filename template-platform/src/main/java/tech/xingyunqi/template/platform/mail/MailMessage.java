package tech.xingyunqi.template.platform.mail;

import java.util.Locale;
import java.util.Map;

/** 模板名对应 {@code templates/mail/{template}.html} 与消息键 {@code mail.{template}.subject}。 */
public record MailMessage(String template, String to, Locale locale, Map<String, Object> variables) {

    public MailMessage {
        variables = Map.copyOf(variables);
    }
}
