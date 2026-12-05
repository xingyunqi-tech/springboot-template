package tech.xingyunqi.template.auth;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;
import tech.xingyunqi.template.mail.MailOutbox;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;
import tech.xingyunqi.template.platform.mail.MailMessage;
import tech.xingyunqi.template.platform.ratelimit.RateLimits;
import tech.xingyunqi.template.platform.ratelimit.SharedRules;
import tech.xingyunqi.template.platform.ratelimit.Subjects;
import tech.xingyunqi.template.platform.security.password.PasswordHashing;
import tech.xingyunqi.template.sessions.ClientInfo;
import tech.xingyunqi.template.sessions.SessionService;
import tech.xingyunqi.template.users.UserAccount;
import tech.xingyunqi.template.users.UserService;

/** 约定 §11.1 邮箱注册、登录、验证与找回密码；密码哈希在事务外执行。 */
@Service
@ConditionalOnText("app.auth.signing-key")
public class EmailAuthService {

    static final String VERIFY_EMAIL_MAIL = "verify-email";
    static final String RESET_PASSWORD_MAIL = "reset-password";

    private final UserService users;
    private final SessionService sessions;
    private final LoginSupport logins;
    private final OneTimeTokens oneTimeTokens;
    private final PasswordHashing passwords;
    private final RateLimits rateLimits;
    private final MailOutbox mail;
    private final IdentityProperties identity;
    private final TransactionOperations transactions;

    EmailAuthService(
            UserService users,
            SessionService sessions,
            LoginSupport logins,
            OneTimeTokens oneTimeTokens,
            PasswordHashing passwords,
            RateLimits rateLimits,
            MailOutbox mail,
            IdentityProperties identity,
            TransactionOperations transactions) {
        this.users = users;
        this.sessions = sessions;
        this.logins = logins;
        this.oneTimeTokens = oneTimeTokens;
        this.passwords = passwords;
        this.rateLimits = rateLimits;
        this.mail = mail;
        this.identity = identity;
        this.transactions = transactions;
    }

    /** 已注册邮箱 409 {@code user.emailTaken}；注册后发送验证邮件。 */
    public LoginResult register(String email, String password, @Nullable String displayName, ClientInfo client) {
        String hash = passwords.hash(password);
        return Objects.requireNonNull(transactions.execute(status -> {
            UserAccount account = users.createWithEmail(email, hash, displayName);
            sendVerification(account.id(), email);
            return logins.login(account, client);
        }));
    }

    /** 邮箱或密码错误 401 {@code auth.invalidCredentials}；只对失败按账号计数。 */
    public LoginResult login(String email, String password, ClientInfo client) {
        String subject = Subjects.account(email);
        rateLimits.ensureAllowed(SharedRules.AUTH_LOGIN_ACCOUNT, subject);
        Optional<UserAccount> account = users.findByEmail(email);
        String hash = account.map(UserAccount::passwordHash).orElse(null);
        if (!passwords.matches(password, hash)) {
            rateLimits.recordFailure(SharedRules.AUTH_LOGIN_ACCOUNT, subject);
            throw new AppException(ErrorCode.AUTH_INVALID_CREDENTIALS);
        }
        rateLimits.clear(SharedRules.AUTH_LOGIN_ACCOUNT, subject);
        UserAccount found = account.orElseThrow();
        if (found.active() && passwords.needsRehash(Objects.requireNonNull(hash))) {
            users.updatePassword(found.id(), passwords.hash(password));
        }
        return logins.login(found, client);
    }

    public void verifyEmail(String token) {
        transactions.executeWithoutResult(
                status -> users.markEmailVerified(oneTimeTokens.consume(token, OneTimeTokens.Purpose.VERIFY_EMAIL)));
    }

    /** 邮箱已验证或账号没有邮箱时不发送。 */
    public void resendVerification(UUID userId) {
        transactions.executeWithoutResult(status -> users.findById(userId)
                .filter(account -> !account.emailVerified() && account.email() != null)
                .ifPresent(account -> sendVerification(account.id(), Objects.requireNonNull(account.email()))));
    }

    /** 邮箱不存在或账号被禁用时同样返回，不发送。 */
    public void forgotPassword(String email) {
        rateLimits.hit(SharedRules.AUTH_MAIL_ACCOUNT, Subjects.account(email));
        transactions.executeWithoutResult(status -> users.findByEmail(email)
                .filter(UserAccount::active)
                .ifPresent(account -> {
                    String token = oneTimeTokens.issue(account.id(), OneTimeTokens.Purpose.RESET_PASSWORD);
                    mail.send(new MailMessage(
                            RESET_PASSWORD_MAIL,
                            email,
                            LocaleContextHolder.getLocale(),
                            Map.of(
                                    "link", identity.link(identity.resetPasswordPath(), token),
                                    "minutes",
                                            OneTimeTokens.Purpose.RESET_PASSWORD
                                                    .ttl()
                                                    .toMinutes())));
                }));
    }

    /** 设置新密码并吊销该用户全部会话。 */
    public void resetPassword(String token, String password) {
        oneTimeTokens.check(token, OneTimeTokens.Purpose.RESET_PASSWORD);
        String hash = passwords.hash(password);
        transactions.executeWithoutResult(status -> {
            UUID userId = oneTimeTokens.consume(token, OneTimeTokens.Purpose.RESET_PASSWORD);
            users.updatePassword(userId, hash);
            sessions.revokeAll(userId);
        });
    }

    private void sendVerification(UUID userId, String email) {
        String token = oneTimeTokens.issue(userId, OneTimeTokens.Purpose.VERIFY_EMAIL);
        mail.send(new MailMessage(
                VERIFY_EMAIL_MAIL,
                email,
                LocaleContextHolder.getLocale(),
                Map.of(
                        "link", identity.link(identity.verifyEmailPath(), token),
                        "hours", OneTimeTokens.Purpose.VERIFY_EMAIL.ttl().toHours())));
    }
}
