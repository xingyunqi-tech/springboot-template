package tech.xingyunqi.template.platform.mail;

import java.util.Objects;
import org.springframework.context.MessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/** Thymeleaf 渲染 {@code templates/mail/*.html}，主题与模板中的 {@code #{...}} 取自 {@link MessageSource}。 */
public final class MailRenderer {

    private final SpringTemplateEngine engine;
    private final MessageSource messages;

    public MailRenderer(MessageSource messages) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/mail/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding("UTF-8");
        resolver.setCheckExistence(true);
        this.engine = new SpringTemplateEngine();
        this.engine.setTemplateResolver(resolver);
        this.engine.setTemplateEngineMessageSource(messages);
        this.messages = messages;
    }

    public RenderedMail render(MailMessage message) {
        Context context = new Context(message.locale(), message.variables());
        String subject = messages.getMessage(
                "mail." + message.template() + ".subject", null, message.template(), message.locale());
        return new RenderedMail(
                Objects.requireNonNullElse(subject, message.template()), engine.process(message.template(), context));
    }
}
