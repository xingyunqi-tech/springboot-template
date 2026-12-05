package tech.xingyunqi.template.auth.provider;

import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;
import tech.xingyunqi.template.auth.LoginResult;
import tech.xingyunqi.template.auth.LoginSupport;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.sessions.ClientInfo;
import tech.xingyunqi.template.users.UserService;

/** 约定 §11.1 第三方登录；账号查找与注册见 {@link UserService#findOrCreateByIdentity}，换取身份的外部调用在事务外。 */
@Service
@ConditionalOnText("app.auth.signing-key")
public class ProviderAuthService {

    private final ProviderClients clients;
    private final UserService users;
    private final LoginSupport logins;
    private final TransactionOperations transactions;

    ProviderAuthService(
            ProviderClients clients, UserService users, LoginSupport logins, TransactionOperations transactions) {
        this.clients = clients;
        this.users = users;
        this.logins = logins;
        this.transactions = transactions;
    }

    public List<AuthProvider> enabled() {
        return clients.enabled();
    }

    public LoginResult login(String providerId, String code, ClientInfo client) {
        AuthProvider provider = clients.require(providerId);
        ProviderIdentity identity = clients.exchange(provider, code);
        return Objects.requireNonNull(transactions.execute(status -> logins.login(
                users.findOrCreateByIdentity(provider.id(), identity.subject(), identity.unionId(), provider.wechat()),
                client)));
    }
}
