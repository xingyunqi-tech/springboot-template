package tech.xingyunqi.template.sessions;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;
import tech.xingyunqi.template.platform.ratelimit.ClientIps;
import tech.xingyunqi.template.platform.ratelimit.RateLimits;
import tech.xingyunqi.template.platform.ratelimit.SharedRules;
import tech.xingyunqi.template.platform.ratelimit.Subjects;
import tech.xingyunqi.template.platform.security.AuthProperties;
import tech.xingyunqi.template.sessions.persistence.RefreshTokenEntity;
import tech.xingyunqi.template.sessions.persistence.RefreshTokenRepository;
import tech.xingyunqi.template.sessions.persistence.SessionEntity;
import tech.xingyunqi.template.sessions.persistence.SessionRepository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 约定 §5.2：会话自登录起最长 {@code AUTH_REFRESH_TTL}；refresh 每次轮换，30 秒宽限期内重放返回同一对令牌，宽限期外重用吊销会话。 */
@Service
@ConditionalOnText("app.auth.signing-key")
public class SessionService {

    static final Duration GRACE = Duration.ofSeconds(30);
    private static final Logger LOG = LoggerFactory.getLogger(SessionService.class);

    private sealed interface Outcome {}

    private record Issued(IssuedTokens tokens) implements Outcome {}

    private record Invalid() implements Outcome {}

    private record Reused() implements Outcome {}

    private final SessionRepository sessions;
    private final RefreshTokenRepository refreshTokens;
    private final SessionUsers users;
    private final JwtIssuer issuer;
    private final SessionRevoker revoker;
    private final AuthProperties properties;
    private final RateLimits rateLimits;
    private final TransactionOperations transactions;
    private final JsonMapper mapper;
    private final Clock clock;

    public SessionService(
            SessionRepository sessions,
            RefreshTokenRepository refreshTokens,
            SessionUsers users,
            JwtIssuer issuer,
            SessionRevoker revoker,
            AuthProperties properties,
            RateLimits rateLimits,
            TransactionOperations transactions,
            JsonMapper mapper,
            Clock clock) {
        this.sessions = sessions;
        this.refreshTokens = refreshTokens;
        this.users = users;
        this.issuer = issuer;
        this.revoker = revoker;
        this.properties = properties;
        this.rateLimits = rateLimits;
        this.transactions = transactions;
        this.mapper = mapper;
        this.clock = clock;
    }

    /** 新建会话并签发令牌；调用方已确认用户可登录。 */
    @Transactional
    public IssuedTokens start(SessionUser user, ClientInfo client) {
        Instant now = now();
        SessionEntity session = sessions.save(new SessionEntity(
                null,
                user.id(),
                client.userAgent(),
                client.ip(),
                now,
                now,
                now.plus(properties.refreshTtl()),
                null,
                null));
        return issue(user, Objects.requireNonNull(session.id()), now);
    }

    public IssuedTokens refresh(String refreshToken, ClientInfo client) {
        byte[] hash = RefreshTokens.hash(refreshToken);
        Optional<RefreshTokenEntity> found = refreshTokens.findByTokenHash(hash);
        rateLimits.hit(
                SharedRules.AUTH_REFRESH,
                found.map(token -> Subjects.session(token.sessionId().toString()))
                        .orElseGet(() -> ClientIps.subject(client.ip())));
        if (found.isEmpty()) {
            throw new AppException(ErrorCode.AUTH_REFRESH_TOKEN_INVALID);
        }
        Outcome outcome = Objects.requireNonNull(transactions.execute(status -> rotate(refreshToken, hash, client)));
        return switch (outcome) {
            case Issued issued -> issued.tokens();
            case Reused ignored -> throw new AppException(ErrorCode.AUTH_REFRESH_TOKEN_REUSED);
            case Invalid ignored -> throw new AppException(ErrorCode.AUTH_REFRESH_TOKEN_INVALID);
        };
    }

    private Outcome rotate(String refreshToken, byte[] hash, ClientInfo client) {
        Instant now = now();
        RefreshTokenEntity token = refreshTokens.lockByTokenHash(hash).orElse(null);
        if (token == null) {
            return new Invalid();
        }
        SessionEntity session = sessions.lockActive(token.sessionId(), now).orElse(null);
        if (session == null) {
            return new Invalid();
        }
        UUID sessionId = Objects.requireNonNull(session.id());
        Instant rotatedAt = token.rotatedAt();
        if (rotatedAt != null) {
            byte[] grace = token.gracePayload();
            if (grace != null && !now.isAfter(rotatedAt.plus(GRACE))) {
                return replay(refreshToken, grace, session);
            }
            LOG.warn("Refresh token reused outside grace period, revoking session {}", sessionId);
            sessions.revokeById(sessionId, now);
            revoker.revokeAfterCommit(List.of(sessionId));
            return new Reused();
        }
        SessionUser user =
                users.find(session.userId()).filter(SessionUser::active).orElse(null);
        if (user == null) {
            return new Invalid();
        }
        IssuedTokens tokens = issue(user, sessionId, session.authenticatedAt());
        refreshTokens.save(new RefreshTokenEntity(
                token.id(),
                token.sessionId(),
                token.tokenHash(),
                now,
                RefreshTokens.encrypt(refreshToken, serialize(tokens)),
                token.createdAt()));
        sessions.touch(sessionId, client.ip(), client.userAgent(), now);
        return new Issued(tokens);
    }

    private Outcome replay(String refreshToken, byte[] grace, SessionEntity session) {
        try {
            JsonNode node =
                    mapper.readTree(new String(RefreshTokens.decrypt(refreshToken, grace), StandardCharsets.UTF_8));
            return new Issued(new IssuedTokens(
                    session.userId(),
                    Objects.requireNonNull(session.id()),
                    node.path("accessToken").asString(),
                    node.path("refreshToken").asString(),
                    node.path("expiresIn").asLong()));
        } catch (GeneralSecurityException | RuntimeException e) {
            LOG.error("Refresh grace payload of session {} cannot be decrypted", session.id(), e);
            return new Invalid();
        }
    }

    private byte[] serialize(IssuedTokens tokens) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("accessToken", tokens.accessToken());
        payload.put("refreshToken", tokens.refreshToken());
        payload.put("expiresIn", tokens.expiresIn());
        return mapper.writeValueAsBytes(payload);
    }

    private IssuedTokens issue(SessionUser user, UUID sessionId, Instant authTime) {
        String refresh = RefreshTokens.generate();
        refreshTokens.save(new RefreshTokenEntity(null, sessionId, RefreshTokens.hash(refresh), null, null, null));
        return new IssuedTokens(
                user.id(), sessionId, issuer.issue(user, sessionId, authTime), refresh, issuer.expiresIn());
    }

    public List<SessionSummary> list(UUID userId) {
        return sessions.findActiveByUserId(userId, now()).stream()
                .map(session -> new SessionSummary(
                        Objects.requireNonNull(session.id()),
                        session.userAgent(),
                        session.ip(),
                        Objects.requireNonNull(session.createdAt()),
                        session.lastActiveAt()))
                .toList();
    }

    /** 吊销本人的一个会话；不存在、已吊销或不属于该用户时 404 {@code auth.sessionNotFound}。 */
    @Transactional
    public void revoke(UUID userId, UUID sessionId) {
        Instant now = now();
        if (sessions.revoke(sessionId, userId, now) == 0) {
            throw new AppException(ErrorCode.AUTH_SESSION_NOT_FOUND);
        }
        revoker.revokeAfterCommit(List.of(sessionId));
    }

    @Transactional
    public void revokeOthers(UUID userId, UUID keep) {
        revoker.revokeAfterCommit(sessions.revokeAllExcept(userId, keep, now()));
    }

    @Transactional
    public void revokeAll(UUID userId) {
        revoker.revokeAfterCommit(sessions.revokeAll(userId, now()));
    }

    /** 删除已过期的会话（refresh 记录随之删除）。 */
    @Transactional
    public int deleteExpired() {
        return sessions.deleteExpiredBefore(now());
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
