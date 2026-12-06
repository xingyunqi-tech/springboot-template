# 架构

对外行为以[约定](platform-conventions.md)为准，本文只写实现。

## 模块

|         模块          |                                     内容                                     |
|---------------------|----------------------------------------------------------------------------|
| `template-platform` | 与业务无关的自动配置（`META-INF/spring/...AutoConfiguration.imports` 注册），业务模块只依赖其公开类型 |
| `template-app`      | 可执行应用，按功能分包；身份模块（`auth`、`users`、`sessions`、`rbac`）只在签发角色装配                 |
| `tools/generator`   | 模块生成器，见 [cli.md](cli.md#模块生成器)                                             |
| `coverage-report`   | JaCoCo 聚合报告与 CI 门槛                                                         |
| `tests/e2e`         | 黑盒 E2E（`-Pe2e`）                                                            |

### template-platform

|        包        |                                                  职责                                                  |
|-----------------|------------------------------------------------------------------------------------------------------|
| `web`           | 成功信封（`ApiResponseAdvice`，`@RawResponse` 除外）、`GlobalExceptionHandler`、Request ID、请求体上限、分页 / 游标 / 排序参数 |
| `error`         | `ErrorCode`（约定 §2 错误码与 HTTP 状态）、`AppException`、校验规则映射                                                |
| `json`          | Jackson 3 配置：时间格式、拒绝标量与枚举的类型转换                                                                       |
| `security`      | API 过滤器链、EdDSA 签发与校验、吊销检查、`PublicEndpoints`、`CurrentUser`、`PermissionRegistry`、近期登录                  |
| `ratelimit`     | GCRA（Redis 或进程内）、`@RateLimit`、约定 §7 与 §11.6 的共享规则                                                    |
| `redis`         | 键前缀 `{OTEL_SERVICE_NAME}:`（吊销键 `auth:revoked:sid:` 与限流键 `rl:` 除外）；未配置 `REDIS_URL` 时不装配 Redis         |
| `idempotency`   | `Idempotency-Key`（`@Idempotent`）：记录首个响应并重放                                                           |
| `identity`      | `UserDataCleaner` 扩展点；验证角色的 `user.deleted` 消费入口（`UserDeletedHandler`）                                |
| `observability` | 访问日志、JSON 日志格式、脱敏、Sentry 事件的 request_id                                                              |
| `storage`       | 文件存储（`local` / `s3`）                                                                                 |
| `mail`          | SMTP 发送                                                                                              |
| `config`        | `DATABASE_URL` / `REDIS_URL` 映射、平台默认属性与 OpenTelemetry 默认值、`@ConditionalOnText`                       |

### template-app

每个功能包内：`web/`（controller、请求 / 响应 DTO）→ 包根（service、领域 record、事件）→ `persistence/`（Spring Data JDBC 实体与仓库、`JdbcClient` 查询，以及本包的 `@EnableJdbcRepositories`）。分层由 `ArchitectureTest` 检查：

- `web` 不访问 `persistence`；service 不依赖 web、Servlet 与分页 / 游标类型
- 功能包之间无环；`files`、`audit`、`todos` 不依赖身份模块
- 实体用 `@Table` 写明复数表名；返回带 `@MappedCollection` 聚合的仓库方法标 `@Transactional`；handler 都有全局唯一的 `@Operation(operationId)` 与 `@PermitAll` / `@PreAuthorize`
- 禁止 MyBatis、Hutool、Sa-Token、`org.dromara`、`jakarta.transaction.Transactional`、字段注入、`@Value`、`System.getenv`、标准输出

|       包        |                   内容                    |
|----------------|-----------------------------------------|
| `auth`         | 邮箱、短信、第三方登录，一次性令牌                       |
| `sessions`     | 会话、access 签发（`JwtIssuer`）、refresh 轮换、吊销 |
| `users`        | 本人资料、用户管理、注销与清理任务                       |
| `rbac`         | 角色、权限码列表与分配                             |
| `verification` | 短信验证码                                   |
| `files`        | 上传、签名下载、文件清理                            |
| `audit`        | `@Audited` 与审计日志查询                      |
| `jobs`         | JobRunr 封装、定时任务登记                       |
| `mail`         | 模板渲染与投递任务                               |
| `kv`           | 带过期的键值存储（Redis 或进程内）                    |
| `integrations` | 短信、微信、支付宝、出站 HTTP                       |
| `todos`        | CRUD 示例，生成器的参考形态                        |
| `cli`          | `AppRole`、`Seeder`                      |

## 请求链路

```text
RequestIdFilter → AccessLogFilter → BodyLimitFilter
  → Spring Security（/metrics 链：METRICS_TOKEN；API 链：Bearer 解析 → EdDSA 校验 → 吊销检查 → CORS）
  → IdempotencyFilter（缓存请求体、捕获响应）
  → DispatcherServlet
      拦截器：AuditInterceptor → RateLimitInterceptor → AuthRequirementsInterceptor → VoidResponseInterceptor → IdempotencyInterceptor
      → 方法安全（@PermitAll / @PreAuthorize）→ controller → service
  → ApiResponseAdvice（成功信封）/ GlobalExceptionHandler、SecurityErrorHandlers（错误信封）
```

- 公开接口（`@PermitAll`）不解析 `Authorization`，携带无效令牌也按匿名处理；另标 `@OptionalAuthentication` 的只接受能通过校验的令牌
- `IdempotencyInterceptor` 排在最后，只记录 handler 产生的响应；重放时设置请求属性，审计拦截器据此不写审计
- 事务在 service 写方法上（`@Transactional`）；密码哈希、存储读写与外部 HTTP 在事务外（`TransactionOperations` 拆分）；提交后副作用用 `@TransactionalEventListener(AFTER_COMMIT)` 或 `Jobs` 投递
- 虚拟线程处理请求，连接池大小即数据库并发上限

## 两种角色

约定 §10。由配置决定，同一镜像：

|                |                             签发角色                             |                         验证角色                          |
|----------------|--------------------------------------------------------------|-------------------------------------------------------|
| 配置             | `AUTH_SIGNING_KEY`                                           | `AUTH_JWKS_URL`（指向签发服务的 `/.well-known/jwks.json`）     |
| 令牌             | 签发与校验；本地公钥集（含 `AUTH_VERIFY_KEYS` 轮换中的旧公钥）                    | 只校验；远程 JWKS 缓存 5 分钟，未知 `kid` 触发刷新，每 30 秒最多请求两次，超时 3 秒 |
| 身份接口           | `auth`、`users`、`sessions`、`rbac` 的接口与 bean                   | 不装配                                                   |
| 迁移             | `common` + `identity`                                        | `common`                                              |
| 吊销检查           | 读写 `auth:revoked:sid:{sid}`                                  | 只读，需与签发服务共用 Redis                                     |
| 邮件             | `MailOutbox` 经 JobRunr 投递（任务参数用由 `AUTH_SIGNING_KEY` 派生的密钥加密） | 不装配 `MailOutbox`，依赖它的 bean 启动失败                       |
| `user.deleted` | 清理任务结束后发布（默认实现写日志，部署时替换传输）                                   | `UserDeletedHandler.handle` 调用本服务的 `UserDataCleaner`  |

验证角色取不到 JWK 集时：5 分钟内成功取到过则把未知 `kid` 视为无效令牌（401），否则 503 `common.serviceUnavailable`。

## 进程角色

`APP_ROLE`：`api`、`worker`、`migrate`、`seed`，见 [cli.md](cli.md)。

## gRPC 接入

模板不含 gRPC 依赖与示例。需要时：

1. 在 `template-app/pom.xml` 加 `spring-boot-starter-grpc-server` 与 `protobuf-maven-plugin`（版本由 Boot BOM 管理），proto 引用 monorepo 的 `contracts/proto/`
2. 服务实现放在对应功能包的 `grpc/` 下，与 `web/` 同层，只调用包根 service
3. 鉴权复用同一个 `JwtDecoder`：服务端拦截器从 metadata 的 `authorization` 取 Bearer 令牌解码，失败返回 `UNAUTHENTICATED`，吊销检查不可用返回 `UNAVAILABLE`
4. 错误码沿用 `ErrorCode`，以 `google.rpc.ErrorInfo` 的 `reason` 携带 `errorKey`

