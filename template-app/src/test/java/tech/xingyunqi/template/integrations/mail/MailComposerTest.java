package tech.xingyunqi.template.integrations.mail;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tech.xingyunqi.template.common.mail.MailTemplates;
import tech.xingyunqi.template.common.mail.OutgoingMail;
import tech.xingyunqi.template.common.web.config.AppProperties;
import tech.xingyunqi.template.common.web.i18n.I18n;

class MailComposerTest {

    static final String HASH = "eyJhbGciOi.pay-load_x";
    static final I18n I18N = I18n.load("en");

    static MailComposer composer(String frontendDomain) {
        AppProperties app = new AppProperties(
                AppProperties.Environment.TEST,
                "Tom's <App> & Co",
                "api",
                frontendDomain,
                "http://localhost",
                "en",
                null,
                0);
        return new MailComposer(new MailTemplates(), I18N, app);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "activation|en|http://localhost:3000, https://b.example|"
                        + "|Confirm email|http://localhost:3000/confirm-email?hash=eyJhbGciOi.pay-load_x",
                "reset-password|zh|https://app.example.com|1762828800000|重置密码"
                        + "|https://app.example.com/password-change?hash=eyJhbGciOi.pay-load_x&expires=1762828800000",
                "confirm-new-email|zh|https://app.example.com||确认电子邮件"
                        + "|https://app.example.com/confirm-new-email?hash=eyJhbGciOi.pay-load_x"
            })
    @DisplayName("主题按语言翻译，链接取首个前端域名，HTML 转义应用名并对链接做 HTML 编码")
    void rendersSubjectLinkAndHtml(
            String template, String lang, String frontend, String expires, String subject, String link) {
        Map<String, String> data =
                expires == null ? Map.of("hash", HASH) : Map.of("hash", HASH, "tokenExpires", expires);
        OutgoingMail mail = composer(frontend).compose(template, "a@b.c", data, lang);
        assertThat(mail.subject()).isEqualTo(subject);
        assertThat(mail.text()).isEqualTo(link + " " + subject);
        assertThat(mail.html())
                .contains("<title>" + subject + "</title>")
                .contains("Tom&#x27;s &lt;App&gt; &amp; Co")
                .contains("<a href=\"" + link.replace("=", "&#x3D;").replace("&expires", "&amp;expires") + "\"");
    }

    @Test
    @DisplayName("未知语言回落默认语言")
    void unknownLanguageFallsBack() {
        OutgoingMail mail = composer("http://x").compose("activation", "a@b.c", Map.of("hash", "h"), null);
        assertThat(mail.subject()).isEqualTo("Confirm email");
        assertThat(mail.text()).isEqualTo("http://x/confirm-email?hash=h Confirm email");
    }

    @Test
    @DisplayName("查询串按 URLSearchParams 编码")
    void queryUsesFormEncoding() {
        OutgoingMail mail = composer("http://x").compose("activation", "a@b.c", Map.of("hash", "a b~c+d*_"), "en");
        assertThat(mail.text()).isEqualTo("http://x/confirm-email?hash=a+b%7Ec%2Bd*_ Confirm email");
    }
}
