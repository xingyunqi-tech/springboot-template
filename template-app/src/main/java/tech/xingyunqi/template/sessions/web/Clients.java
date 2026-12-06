package tech.xingyunqi.template.sessions.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.ratelimit.ClientIps;
import tech.xingyunqi.template.sessions.ClientInfo;

/** 从请求取客户端 IP（按 {@code TRUSTED_PROXIES}）与 {@code User-Agent}。 */
@Component
@ConditionalOnText("app.auth.signing-key")
public class Clients {

    private final ClientIps clientIps;

    public Clients(ClientIps clientIps) {
        this.clientIps = clientIps;
    }

    public ClientInfo of(HttpServletRequest request) {
        return new ClientInfo(clientIps.resolve(request), request.getHeader(HttpHeaders.USER_AGENT));
    }
}
