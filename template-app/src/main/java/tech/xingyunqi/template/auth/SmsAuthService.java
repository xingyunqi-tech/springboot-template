package tech.xingyunqi.template.auth;

import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.ratelimit.RateLimits;
import tech.xingyunqi.template.platform.ratelimit.SharedRules;
import tech.xingyunqi.template.platform.ratelimit.Subjects;
import tech.xingyunqi.template.sessions.ClientInfo;
import tech.xingyunqi.template.users.UserService;
import tech.xingyunqi.template.verification.SmsCodes;
import tech.xingyunqi.template.verification.SmsScene;

/** 约定 §11.1 短信登录：未注册的手机号自动注册。 */
@Service
@ConditionalOnText("app.auth.signing-key")
public class SmsAuthService {

    private final SmsCodes codes;
    private final UserService users;
    private final LoginSupport logins;
    private final RateLimits rateLimits;
    private final TransactionOperations transactions;

    SmsAuthService(
            SmsCodes codes,
            UserService users,
            LoginSupport logins,
            RateLimits rateLimits,
            TransactionOperations transactions) {
        this.codes = codes;
        this.users = users;
        this.logins = logins;
        this.rateLimits = rateLimits;
        this.transactions = transactions;
    }

    public void send(String phone, SmsScene scene) {
        codes.send(phone, scene);
    }

    /** 只对失败按账号计数（{@code auth-login-account}）。 */
    public LoginResult login(String phone, String code, ClientInfo client) {
        String subject = Subjects.account(phone);
        rateLimits.ensureAllowed(SharedRules.AUTH_LOGIN_ACCOUNT, subject);
        try {
            codes.verify(phone, SmsScene.LOGIN, code);
        } catch (RuntimeException e) {
            rateLimits.recordFailure(SharedRules.AUTH_LOGIN_ACCOUNT, subject);
            throw e;
        }
        rateLimits.clear(SharedRules.AUTH_LOGIN_ACCOUNT, subject);
        return Objects.requireNonNull(transactions.execute(status -> {
            return logins.login(users.findOrCreateByPhone(phone), client);
        }));
    }
}
