# 认证与授权

令牌、会话、角色与权限码、各接口的行为见约定 §5、§11；本文只写实现与配置。

## 令牌

|     项     |                                                           实现                                                           |
|-----------|------------------------------------------------------------------------------------------------------------------------|
| access 签发 | `JwtIssuer`：`AUTH_SIGNING_KEY`（Ed25519 PKCS#8 PEM）签名，头部 `alg: EdDSA`、`kid` 为 RFC 7638 指纹；有效期 `AUTH_ACCESS_TTL`（默认 15m） |
| 公钥集       | `GET /.well-known/jwks.json`：当前公钥与 `AUTH_VERIFY_KEYS` 中轮换期的旧公钥                                                         |
| access 校验 | `EdDsaJwtDecoders`：`Ed25519KeySelector` 选键、`TokenValidators` 校验 `exp`（偏差 30 秒）、`nbf`、`iss`、`aud`，再做吊销检查                |
| refresh   | 32 字节随机值（base64url），库中只存 SHA-256；每次刷新轮换，30 秒宽限期内重放返回同一对令牌（AES-256-GCM 加密保存，密钥由旧 refresh 经 HKDF 派生），宽限期外重用吊销整个会话        |
| 会话        | `sessions` 表；自登录起最长 `AUTH_REFRESH_TTL`（默认 720h），轮换不延长                                                                  |
| 吊销        | 登出、改密、禁用、注销等写入 `auth:revoked:sid:{sid}`（事务提交后写入，TTL 为 access 有效期 + 60 秒）；校验时读取，Redis 不可用时 503                          |
| 角色到权限码    | `AccessTokenConverter`：`roles` claim → `PermissionRegistry` 中的权限码，另加 `ROLE_<code>`                                     |

`AUTH_ACCEPT_ALGS` 默认 `EdDSA`。签发与验证两种角色见 [architecture.md](architecture.md#两种角色)。

## 登录方式

|  方式   |                                                             实现                                                              |
|-------|-----------------------------------------------------------------------------------------------------------------------------|
| 邮箱    | `EmailAuthService`：注册、登录、邮箱验证、重发验证邮件、找回与重置密码；邮件经 JobRunr 投递，链接指向 `APP_FRONTEND_URL`                                         |
| 短信    | `SmsAuthService`：未注册的手机号自动注册；验证码由 `SmsCodes` 管理（6 位、5 分钟、冷却与每日上限、失败锁定），`SMS_MOCK_MODE` 下固定验证码并只写日志                          |
| 第三方   | `ProviderAuthService`：`wechat_miniapp`、`wechat_app`、`alipay`；身份存 `user_identities`，未配置的提供方不出现在 `GET /api/v1/auth/providers` |
| 一次性令牌 | `OneTimeTokens`：邮箱验证与重置密码，只存 SHA-256，用后失效，同类新令牌签发后旧令牌失效                                                                     |

密码：argon2id（m=19456 KiB、t=2、p=1），同时进行的哈希数受 `PASSWORD_HASH_CONCURRENCY`（默认 2）限制，在事务外执行；账号不存在时对固定假哈希校验一次。

## 授权

- handler 标 `@PermitAll`（公开）、`@PermitAll @OptionalAuthentication`（可选登录）或 `@PreAuthorize`；缺少注解的 handler 首次使用时失败
- 权限码：平台权限码 `user:read`、`user:write`、`role:read`、`role:write`、`audit:read` 只授予 `admin`；模块通过 `Permissions.Contributor` bean 声明私有权限码与授予的角色（如 `todo:read` / `todo:write` 只授予 `admin`），`admin` 拥有全部
- `@RequireRecentLogin`：`auth_time` 超过 10 分钟时 403 `auth.reauthRequired`；`@RequireVerifiedEmail`：邮箱未验证时 403 `auth.emailNotVerified`
- 最后一个 `admin` 不能被移除角色、禁用或删除（`LastAdminGuard`，事务内加锁）

## 限流

约定 §7、§11.6 的共享规则（`SharedRules`）总是生效：登录按 IP、失败登录按账号、注册与邮件按 IP、短信、refresh 按会话。`RATE_LIMIT_ENABLED` 只影响服务私有规则；未标 `@RateLimit` 的接口按 `RATE_LIMIT_DEFAULT`（默认 `600/1m,100`）。客户端 IP 按 `TRUSTED_PROXIES` 解析 `X-Forwarded-For`。

## 注销与数据清理

`DELETE /api/v1/me` 软删用户、删除第三方身份并吊销全部会话；提交后投递 `UserPurgeJob`，依次调用各模块的 `UserDataCleaner`，再置空个人信息并发布 `user.deleted`。注销超过 1 小时仍未清理完成的用户由定时任务 `users-purge-pending` 重新投递。

## 配置

|                   变量                   |                                 说明                                 |
|----------------------------------------|--------------------------------------------------------------------|
| `AUTH_SIGNING_KEY`                     | 签发角色的私钥（PEM），与 `AUTH_JWKS_URL` 恰好设置一个；生产要求见 [deploy.md](deploy.md) |
| `AUTH_JWKS_URL`                        | 验证角色的 JWKS 地址                                                      |
| `AUTH_VERIFY_KEYS`                     | 轮换期间仍接受的旧公钥（PEM 公钥列表，可空）                                           |
| `AUTH_ISSUER` / `AUTH_AUDIENCE`        | `iss` / `aud`                                                      |
| `AUTH_ACCESS_TTL` / `AUTH_REFRESH_TTL` | 默认 `15m` / `720h`                                                  |
| `PASSWORD_HASH_CONCURRENCY`            | 默认 2                                                               |
| `APP_FRONTEND_URL`                     | 邮件链接的前端地址；生产的签发角色必填                                                |
| `SMS_*`、`WECHAT_*`、`ALIPAY_*`          | 短信与第三方登录                                                           |

