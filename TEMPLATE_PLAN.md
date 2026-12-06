# springboot-template 方案 v2

> 编写日期：2026-11-17。
>
> 目标：
>
> 1. 独立的 Java 后端模板，使用当前最新稳定的 Spring 技术栈与惯用写法；
> 2. 对外行为遵守《跨语言平台约定》[`docs/platform-conventions.md`](docs/platform-conventions.md)（下文记作「约定」，引用写作「约定 §n」）；本仓库导出自己的 OpenAPI 文档供任意前端生成客户端，不与具体前端业务绑定；
> 3. 只提供基础能力 + 一个 CRUD 示例模块；
> 4. 可作为 monorepo 中的签发服务或验证服务，与 Go / Python 服务共存（约定 §10）。
>
> 本文只描述目标状态与从 v1 迁移的步骤。约定已规定的内容（路径、信封、错误码、校验错误、分页、数据类型、令牌、请求头、限流、日志字段、公共环境变量、身份与文件接口）只引用章节，不重复。

---

## 0. 现状（v1，已 push，M0–M5 完成）

| 项 | v1 实现 |
|---|---|
| 定位 | 与 nestjs-template 逐字节契约一致：`/docs-json` 输出 nestjs 基线原文，Express 路由语义，成功一律 HTTP 200，错误 `{code: <HTTP>, message, data}` |
| 契约 | spec-first：`template-contract`（openapi-generator 7.27.0 生成 `*Api` + DTO）、`template-views`（手写响应视图）、`tools/openapi-tools`（codegen 输入叠加）、`openapi/{nestjs-baseline.json,validation.json,SOURCE,nest_handlers.json,scope.yaml,codegen-overlay.yaml}`；`template-app/pom.xml` 把基线、`validation.json`、`nest_handlers.json`、`db/nestjs-schema.sql` 复制进 jar |
| 校验 | `template-common-web/validation`：`ClassValidatorEngine` + validator.js 移植，按 `validation.json` 执行，约 4516 条 nestjs oracle 用例 |
| 认证 | 自写 jsonwebtoken 兼容 HS256 JWT + MVC `RouteAuthInterceptor` + 自定义鉴权注解；refresh 为 JWT；`spring-security-crypto` 只做 argon2id / bcrypt |
| 持久层 | MyBatis（经 MyBatis-Plus starter）注解 SQL；表结构照搬 nestjs（camelCase 列、int 主键、uuid v4、`timestamp without time zone`）；`db/nestjs-schema.sql` 快照比对 |
| 模块 | core：auth、users、permissions、session；infrastructure：throttler、health、metrics、queue、scheduler、audit、alerting、accountcleanup、files；integrations：mail、sms、wechat、alipay、http；modules：config、regions、notifications、addresses、favorites、feedbacks、consents、appprofile、home |
| 基础设施 | GCRA 限流（键 `throttle:<sha>:default:gcra`）、Keyv 格式缓存、`lock:` 锁、JobRunr 9.0.3（表在固定的 `jobrunr` schema）、Handlebars 邮件、nestjs 同名 Prometheus 指标、自写流式 multipart（`spring.servlet.multipart.enabled: false`）、OTel、Sentry |
| 测试 / CI | 单元、集成（Testcontainers）、契约（`OpenApiContractIT` 逐字节比对共享产物并生成 `docs/contract.md`）、E2E、parity（对照 nestjs）；check.yml 含 contract、parity job；drift.yml 每周比对 nestjs；`ci/test-floor.properties` 下限 unit=5050（主要来自 oracle 用例）、integration=290 |
| 规模 | template-app 主代码 194 类 / 测试 86 类；template-common 9 个 starter 主代码 139 类 / 测试 26 类；parity 15 类 |

---

## 1. 范围

### 1.1 做

| 类别 | 内容 |
|---|---|
| 平台 | 配置、结构化日志、响应信封与错误（约定 §2）、i18n（zh / en）、限流（约定 §7、§11.6）、健康检查与指标（约定 §1、§8）、OTel、Sentry、OpenAPI 导出与 Scalar 文档 |
| 身份（签发角色） | 约定 §11.1–§11.4：邮箱 + 密码、短信验证码登录、可选第三方 provider（`wechat_miniapp`、`wechat_app`、`alipay`，默认关闭，配置凭据后启用）、当前用户、会话、管理接口；令牌按约定 §5 |
| 权限 | 约定 §5.5：角色与平台权限码由代码固定，`@PreAuthorize` 方法级校验 |
| 文件 | 约定 §11.5；存储 local / S3 兼容 |
| 邮件 | SMTP，Thymeleaf 模板（验证邮箱、重置密码） |
| 队列 / 定时 | JobRunr（Postgres 存储，本服务 schema 内），重试、退避、集群单实例 recurring job |
| 审计 | 写操作审计日志与管理员查询 |
| 模块生成器 | `make module NAME=<name>` 生成 controller / service / repository / 迁移 / 测试骨架 |
| CRUD 示例 | `todos`：分页、游标、排序白名单、校验、`Idempotency-Key`、私有权限码、审计 |
| monorepo 共存 | 独占 schema、签发 / 验证两种角色、`user.deleted` 事件、gRPC 接入说明（§5.7） |

### 1.2 删除

| 对象 | 理由 |
|---|---|
| regions、addresses、favorites、feedbacks、consents、app-profile、notifications | 通用业务模块，不属于基础功能 |
| config 模块（`ConfigDefinitions`：`ai.*`、`practice.*`、`wrongBook.*`、`consent.*`、`agreement.*`、`app.profile`、`alert.thresholds`） | 远程业务配置项登记表，内容全部是考试业务与小程序配置 |
| home（`GET /` 欢迎接口） | 约定未定义 |
| 告警（`admin_alert` 表、`AdminAlertService`、站内通知） | 告警由 Sentry 与基于指标的告警规则承担；库内告警表还依赖已删除的 notifications |
| 账号注销的补偿机制（`account_cleanup` 表、补偿 recurring job、管理员补偿接口） | 重试由 JobRunr 承担；**账号注销本身保留**（约定 §11.2 `deleteMe`，应用商店与小程序平台也要求提供） |
| 手机号 + 密码登录、邮箱换绑确认、微信手机号登录、微信订阅消息 | 约定 §11 未定义；微信手机号改为绑定（`bindPhoneWithWechat`） |
| S3 预签名直传、文件用途 `private-image` / `content-image` / `audio` / `import` / `export` | 约定 §11.5 只要求 `avatar`；直传属于可选扩展，见 §15 |
| 健康检查中的微信 / 支付宝探测、堆内存阈值 | 约定 §1：`ready` 只检查本服务必需依赖 |
| 与 nestjs 对照的全部设施 | 见 §13.1 |

### 1.3 不做

后台菜单 / 部门 / 字典、数据权限、运行时可编辑的角色、工作流、多租户、支付、推送、站内信、Excel 导入导出、接口加解密、图片验证码。

---

## 2. 技术栈（2026-11-17 核对，来源见文末）

| 类别 | 选型 | 版本 | 变更 |
|---|---|---|---|
| 语言 | Java（Temurin） | 25 LTS（25.0.5+8） | 保留；27 非 LTS |
| 构建 | Maven + Wrapper | 3.10.1 / 3.3.4 | Maven 3.10.0 → 3.10.1；Maven 4 仍是 4.0.0-rc-7 |
| 框架 | Spring Boot | 4.1.2 | 保留；4.2.0-RC2 未 GA，由 Renovate 升级 |
| Web | Spring MVC + Tomcat 11.0.27 + 虚拟线程 | Boot 管理 | 保留；删除 Express 语义适配，框架默认路由即满足约定 §1 |
| JSON | Jackson 3.1.7 | Boot 管理 | 保留；删除 JS 兼容模块，只保留约定 §4 的时间、空值、规范化与禁止标量强转配置 |
| 校验 | Jakarta Bean Validation（Hibernate Validator 9.1.5.Final） | Boot 管理 | **改**：DTO 注解校验，映射到约定 §2.3（§4.2），删除 class-validator 复刻 |
| 安全 | Spring Security 7.1.2：`oauth2-resource-server` + 方法安全 | Boot 管理 | **改**：取代自写拦截器与鉴权注解，理由见 §2.1 |
| JWT | Nimbus JOSE + JWT（`spring-security-oauth2-jose` 传递依赖，Boot BOM 不管理） | 10.9.1（最新 10.10） | **改**：HS256 自写实现换为 EdDSA；签名与验签用 JDK `Signature("Ed25519")` 实现 Nimbus 的 `JWSSigner` / `JWSVerifier`，不引入 Tink（§5.1） |
| 密码哈希 | `Argon2PasswordEncoder` + BouncyCastle | 1.87 | 1.86 → 1.87；删除 bcrypt 兼容与 md5 预处理 |
| 持久层 | **Spring Data JDBC** + `JdbcClient` | 4.1.2（Spring Data 2026.0.2） | **改**：取代 MyBatis-Plus 3.5.18.1，取舍见 §2.1 |
| 迁移 | Flyway（`spring-boot-starter-flyway` + `flyway-database-postgresql`） | 12.4.0（Boot 管理；最新 13.12.2） | 保留，依赖从 `template-common-mybatis` 迁到 `template-app` |
| 数据库 | PostgreSQL + JDBC 42.7.14 + HikariCP | 18（18.7） | 只支持 18：主键默认值用内置 `uuidv7()` |
| UUIDv7 | java-uuid-generator（`com.fasterxml.uuid`） | 5.2.0 | 新增：应用侧生成主键 |
| 缓存 / 锁 / 限流 | Redis + Spring Data Redis（Lettuce 7.5.2）+ Spring Cache | Redis 8.10（8.10.3） | 保留 Lettuce；缓存改用 Spring Cache，删除 Keyv 格式 |
| 队列 + 定时 | JobRunr（`jobrunr-spring-boot-4-starter`） | 9.0.5 | 9.0.3 → 9.0.5；表改放本服务 schema（§7） |
| OpenAPI | **springdoc-openapi**（`webmvc-api` + `webmvc-scalar`） | 3.2.0（基于 Boot 4.1.2 构建） | **改**：code-first，取代 openapi-generator 7.27.0 |
| 邮件 | `spring-boot-starter-mail`（`JavaMailSender`）+ Thymeleaf | Boot 管理 | **改**：删除 Handlebars 4.5.8 与自写 SMTP 传输层 |
| 对象存储 | AWS SDK for Java v2（S3） | 2.59.3 | 2.57.13 → 2.59.3；删除 commons-fileupload2，用 Servlet 标准 multipart |
| HTTP 客户端 | Spring `RestClient` | Framework 7.0.10 | 保留（短信、微信、支付宝） |
| 指标 | Micrometer 1.17.2 + Prometheus；Spring Framework 7 的 `OpenTelemetryServerRequestObservationConvention` | Boot 管理 | **改**：指标名与标签按约定 §8，删除 nestjs 同名指标与自写 HTTP 指标过滤器 |
| 链路 | `spring-boot-starter-opentelemetry`（OTel 1.62.0、Micrometer Tracing 1.7.2） | Boot 管理 | 保留；读取标准 `OTEL_*`（§8） |
| 错误上报 | `sentry-spring-boot-4-starter` | 8.65.0 | 8.64.0 → 8.65.0 |
| 空安全 | JSpecify 1.0.1 + Error Prone 2.52.0 + NullAway 0.14.4 | — | NullAway 0.14.3 → 0.14.4 |
| 测试 | JUnit 6.0.3、Mockito 5.23.0、AssertJ 3.27.7（Boot 管理）、Testcontainers 2.0.5、GreenMail 2.1.15、ArchUnit 1.5.1 | — | GreenMail 2.1.8 → 2.1.15；删除 jackson-dataformat-yaml（只用于读 `scope.yaml`） |
| 质量 | Spotless 3.11.0 + palantir-java-format 2.103.0、Checkstyle 14.4.0、JaCoCo 0.8.16、CycloneDX 2.9.3 | — | 保留 |
| 工程工具 | prek、Trivy、gitleaks、typos、actionlint、zizmor、hadolint、Renovate | v1 固定版本 | 保留，版本由 Renovate 维护 |

### 2.1 关键取舍

| 问题 | 结论 | 理由 |
|---|---|---|
| 认证是否用 Spring Security | 用：`SecurityFilterChain` + `oauth2ResourceServer` + `@EnableMethodSecurity(jsr250Enabled = true)` | Bearer 令牌解析、401 / 403 入口、CORS 都在标准过滤器链中处理；`@PreAuthorize` / `@PermitAll` 替代自定义鉴权注解与启动期注册表；`JwtDecoder` 可整体替换，EdDSA 的缺口只在解码器内部补齐（§5.1） |
| 持久层 | Spring Data JDBC（聚合 + 派生查询）+ `JdbcClient`（复杂查询、行锁、条件更新） | Boot 一等支持，record 实体、无懒加载与脏检查；比 MyBatis-Plus 少一套 Mapper 与插件，比 jOOQ 少一步代码生成；备选 jOOQ 见 §15 |
| OpenAPI | code-first：springdoc 从 controller + DTO 生成，CI 导出到 `openapi/openapi.json` 比对 | 唯一事实来源是代码；Bean Validation 约束自动进入 schema；约定 §1 的「入库 + CI 比对」由导出测试承担 |
| gRPC | 不作为默认依赖，只写接入说明 | 约定 §10 为建议；Boot 4.1.2 BOM 已管理 Spring gRPC 1.1.2、protobuf-maven-plugin 5.1.11、protobuf-java 4.36.2，需要时加依赖即可 |
| JPA / Hibernate、Spring Modulith、MapStruct、GraalVM native image | 不选 | 实体状态管理在条件更新、行锁场景下不直观；模块边界由 ArchUnit 覆盖；DTO 转换量小；JobRunr 与 Spring Data 反射多，长驻服务不需要毫秒级启动 |

---

## 3. 模块与目录结构

### 3.1 Maven 模块

```
springboot-template/
├── pom.xml                      # parent：spring-boot-starter-parent 4.1.2，质量门禁，profiles（ci / e2e）
├── template-platform/           # 自动配置 starter，monorepo 内其他 Java 服务可复用
├── template-app/                # 应用
├── tools/generator/             # 模块生成器（B3 暂移出 reactor，B5 加回）
├── tests/e2e/                   # 黑盒 E2E（-Pe2e）
├── coverage-report/             # JaCoCo report-aggregate
├── ci/                          # CiGate.java（覆盖率与测试数量门禁）、test-floor.properties、flyway/pom.xml
├── openapi/openapi.json         # 导出文档（入库，CI 比对）
├── docker/  deploy/  scripts/  config/  docs/
└── Makefile  Dockerfile  .env.example  CLAUDE.md  AGENTS.md（→ CLAUDE.md 的符号链接）  README.md
```

`template-platform`（`tech.xingyunqi.template.platform`）：

| 包 | 内容 |
|---|---|
| `web` | `ApiResponse` 信封与 `ResponseBodyAdvice`（作用范围见 §4.1）、`@RawResponse`、`@NoApiPrefix`、异常处理（`@RestControllerAdvice` + 过滤器层共用的 `ErrorWriter`）、`ApiErrorBody`（`@Schema(name = "ErrorResponse")`）与 `ValidationErrorBody`（`@Schema(name = "ValidationErrorResponse")`）、分页（`PageQuery`、`CursorQuery`、`SortSpec`、`PageResponse`、`CursorResponse`）、`RequestIdFilter`、`LocaleResolver`、`BODY_LIMIT` 过滤器 |
| `error` | `AppException(ErrorCode, data)`、`ErrorCode` 枚举（逐条对应约定 §2.4）、Bean Validation 与 Jackson 异常到约定 §2.3 的映射 |
| `json` | Jackson 时间、空值、邮箱 / 手机号规范化反序列化器（约定 §4）、禁止标量强转 |
| `security` | 过滤器链、EdDSA `JwtDecoder` 与校验器、吊销检查、`PublicEndpoints`、`Role` 枚举与平台权限码、`PermissionRegistry` 扩展点（各服务声明私有权限码及授予的角色）、`@RequireRecentLogin`、`@RequireVerifiedEmail`、CORS（约定 §6） |
| `identity` | `UserDataCleaner` 接口（按 `userId` 清理本服务数据），签发角色的 `UserPurgeJob` 与验证角色的 `UserDeletedHandler` 都调用它 |
| `ratelimit` | GCRA（Redis Lua + 进程内实现）、`@RateLimit(rule, subject)`、客户端 IP 解析 |
| `redis` | `LockService`、`{OTEL_SERVICE_NAME}:` 键前缀、Spring Cache 配置 |
| `idempotency` | `@Idempotent` 拦截器与 springdoc `OperationCustomizer`（为标注的接口在文档中声明 `Idempotency-Key` 头参数） |
| `observability` | 日志格式化器与掩码、访问日志、HTTP 观测约定、Sentry 事件处理 |
| `storage` | `FileStorage`：local / s3；内容类型识别（文件头魔数） |
| `mail` | 模板渲染 + `JavaMailSender`；`MAIL_HOST` 未设置时记录日志不发送（仅非生产） |
| `config` | `DatabaseUrlEnvironmentPostProcessor`：`DATABASE_URL`（libpq URI）→ `spring.datasource.url` / `username` / `password`，查询参数（`sslmode` 等）原样转为 JDBC 参数 |

### 3.2 template-app 包结构

```
tech.xingyunqi.template/
├── auth/          # 约定 §11.1：邮箱、短信、provider、refresh、登出、JWKS、JwtIssuer
│   └── provider/  # wechat（miniapp / app / 手机号）、alipay，条件装配
├── users/         # 约定 §11.2–§11.3 的用户部分；注销与 UserPurgeJob
├── sessions/      # 会话、refresh 轮换、我的设备
├── rbac/          # setUserRoles、listRoles、listPermissions
├── files/         # 约定 §11.5
├── audit/
├── jobs/          # JobRunr 配置、recurring job 登记
├── todos/         # CRUD 示例，声明私有权限码 todo:read、todo:write
├── integrations/  # sms（阿里云 Dysms）
└── cli/           # AppRole（api / worker / migrate / seed）、Seeder、管理命令
```

### 3.3 分层

| 子包 | 内容 | 规则（ArchUnit） |
|---|---|---|
| `web` | `@RestController`、请求 / 响应 DTO（record + Bean Validation + `@Schema`） | 不访问 `persistence`；不含业务逻辑；每个 handler 有 `@Operation(operationId)` 且全局唯一；公开 handler 标 `@PermitAll`，其余标 `@PreAuthorize` |
| （包根） | `*Service`、领域 record、事件 | 不依赖 `web`、Servlet、DTO |
| `persistence` | Spring Data JDBC 实体（每个实体 `@Table` 写明复数表名）与 `Repository`、`JdbcClient` 查询 | 只被本包 service 使用 |

- 事务：service 公共写方法 `@Transactional`；外部 HTTP 调用、密码哈希不在事务内。
- 提交后副作用（JobRunr 投递、邮件入队）用 `@TransactionalEventListener(phase = AFTER_COMMIT)` + `@Async`（虚拟线程执行器）：回调时原事务连接尚未归还，异步执行使原线程不等待第二个连接；投递失败记日志并上报 Sentry，`UserPurgeJob` 另有 recurring 补投（§7）。
- 虚拟线程：同一线程持有连接时不再申请第二个连接（不用 `REQUIRES_NEW`）。
- 配置只通过 `@ConfigurationProperties` record（`@Validated`）读取；`application.yml` 只写 `${ENV:default}`。
- `todos` 是生成器输出的参考形态：`web/TodoController`、`web/{CreateTodoRequest,UpdateTodoRequest,TodoResponse}`、`TodoService`、`TodoPermissions`、`persistence/{Todo,TodoRepository}`、`V*__todos.sql`、`TodoIT`。

---

## 4. API 约定落地

### 4.1 总表

| 约定 | 落地方式 |
|---|---|
| §1 路径 | `PathMatchConfigurer.addPathPrefix("/api/v1", …)`，谓词为「本包下的 `@RestController` 且未标 `@NoApiPrefix`」；只有 `JwksController` 标 `@NoApiPrefix` |
| §1 运维端点与 OpenAPI | 见 §8；`springdoc.api-docs.path=/openapi.json`、Scalar `/docs`，`DOCS_ENABLED` 控制；`OpenApiCustomizer` 加 `bearerAuth`、信封包装后的成功 schema、错误响应引用 `ErrorResponse` / `ValidationErrorResponse` |
| §1 路由 | Spring MVC 7 默认即区分大小写、不做尾斜杠匹配；`HttpRequestMethodNotSupportedException` → 405 `common.methodNotAllowed`，`Allow` 取 `getSupportedHttpMethods()` |
| §2.1 成功 | `ResponseBodyAdvice` 用 `@RestControllerAdvice(basePackages = "tech.xingyunqi.template")`，`supports()` 另排除 `@RawResponse`；actuator（`/health/*`、`/metrics`）与 springdoc（`/openapi.json`）不在该包下，不被包装；创建 `@ResponseStatus(CREATED)`，异步受理 `ACCEPTED`；`void` 输出 `data: null` |
| §2.2 / §2.4 错误 | `ErrorCode` 持有 `errorKey`、HTTP 状态、`code`；`message` 由 `MessageSource` 按 `errorKey` 翻译；未捕获异常 500 `common.internalError` 且不含异常信息；`HttpMediaTypeNotSupportedException` → 415；非法 JSON → 400 `common.malformedJson`；超 `BODY_LIMIT` → 413 `common.payloadTooLarge`；第三方调用失败 → 502 `common.badGateway` |
| §2.2 401 / 403 | 全局 advice 不处理 `AuthenticationException` / `AccessDeniedException`（含 `AuthorizationDeniedException`），原样重新抛出交给 `ExceptionTranslationFilter`：匿名 → `AuthenticationEntryPoint`（401），已认证 → `AccessDeniedHandler`（403 `common.forbidden`）；401 的 `errorKey` 与 `WWW-Authenticate` 见 §5.1 |
| §2.3 校验 | 见 §4.2 |
| §3 分页 | `PageQuery` / `CursorQuery` record；游标为 base64url 编码的 `(排序键, id)`；`sort` 白名单在 controller 声明；非法 `sort` / `cursor` → 422 `query.sort` / `query.cursor` |
| §4 数据类型 | 主键 UUIDv7；`Instant` 输出毫秒精度 `Z`，输入接受任意偏移；枚举 `@JsonValue` 小写 snake_case；`JsonInclude.ALWAYS`；邮箱、手机号在反序列化时规范化；关闭标量强转（`MapperFeature.ALLOW_COERCION_OF_SCALARS` 与 `CoercionConfigs` 中字符串 ↔ 数字 / 布尔的转换），使类型不符进入 422 |
| §6 请求头 | `RequestIdFilter`（最高优先级，写 MDC 与响应头）；`LocaleResolver` 按 q 值匹配；`@Idempotent` 拦截器：Redis `{service}:idem:{主体}:{方法}:{路径}:{键}`，存请求体 SHA-256 与 2xx / 4xx 响应，5xx 删除该键；CORS 用 Spring Security `CorsConfigurationSource` |
| §7 / §11.6 限流 | 见 §8 |
| §8 日志 | 见 §8 |

i18n：`MessageSource` 读取 `messages_{zh,en}.properties`（错误键、校验消息、邮件文案），Hibernate Validator 共用同一个 `MessageSource`。

### 4.2 校验错误映射（约定 §2.3）

| 来源 | 处理 |
|---|---|
| `MethodArgumentNotValidException`、`HandlerMethodValidationException`、`BindException`（record 查询参数） | 每个 `FieldError` / `ConstraintViolation` 一项；`params` 取自 `ConstraintDescriptor.getAttributes()`（去掉 `message`、`groups`、`payload`）；绑定阶段错误码为 `typeMismatch` 的 `FieldError` → `rule: type`；查询参数对象的 `field` 加 `query.` 前缀，`@PathVariable` 加 `path.` |
| 约束 → `rule` | `@NotNull` / `@NotBlank` / `@NotEmpty` → `required`；`@Email` → `email`；`@URL` → `url`；`@UUID` → `uuid`；`@Min` / `@Max` / `@DecimalMin` / `@DecimalMax` / `@Positive` → `min` / `max`；字符串长度用 Hibernate Validator `@CodePointLength`（按 Unicode 码点计数），按实际长度与 `min` / `max` 比较决定 `minLength` / `maxLength`；集合与数组用 `@Size` → `minItems` / `maxItems`；`@Pattern` → `pattern`；`@Past` / `@Future` 等日期约束 → `format`；自定义 `@Exists` → `exists`；其他自定义约束 → 注解名 lowerCamelCase。映射表外的注解、字符串字段上的 `@Size` 在启动时失败 |
| `HttpMessageNotReadableException` 的原因为 `MismatchedInputException` / `InvalidFormatException` | 422，`field` 由 `getPath()` 拼成；目标类型为枚举时 `rule: enum`；目标类型为 `LocalDate` / `Instant` / `OffsetDateTime` / `ZonedDateTime` 且输入为字符串时 `rule: format`，`params.format` 为 `date` / `date-time`；否则 `type`；Jackson 在第一处失败即停止，只报这一项（约定 §2.3 允许） |
| `MethodArgumentTypeMismatchException`、`MissingServletRequestParameterException`、`MissingServletRequestPartException` | 422，`field` 按参数来源加 `query.` / `path.` 前缀（multipart 部件不加前缀），`rule` 为 `type` / `required` |
| 业务层「引用的资源不存在」（如 `setUserRoles` 的未知角色、`updateMe` 的 `avatarFileId`） | service 抛 `ValidationException.of(field, "exists")`，同一写出器输出 |

---

## 5. 认证与权限

### 5.1 令牌（约定 §5.1–§5.3）

| 项 | 做法 |
|---|---|
| EdDSA 支持现状（已确认） | spring-security-oauth2-jose 7.1.2 的 `SignatureAlgorithm` 无 EdDSA，Boot 的 `jws-algorithms` 只认该枚举；Nimbus 10.9.1 / 10.10 的 `DefaultJWSVerifierFactory` 不含 Ed25519，`OctetKeyPair.toPublicKey()` 抛异常，`KeyConverter` 跳过 OKP；`Ed25519Signer` / `Ed25519Verifier` 依赖 optional 的 Tink |
| 解码器 | 两种角色都显式声明 `JwtDecoder` bean：`new NimbusJwtDecoder(jwtProcessor)`；`jwtProcessor` 为 `DefaultJWTProcessor`，设置自定义 `JWSKeySelector`（要求头部 `kid`，只接受 `kty: OKP`、`crv: Ed25519` 的 JWK，`x` 转为 JDK `EdECPublicKey`；算法集合默认 `{EdDSA}`，按约定 §5.1 的 RFC 9864 说明可配置为同时接受 `Ed25519`）、自定义 `JWSVerifierFactory`（JDK `Signature.getInstance("Ed25519")`），并 `setJWTClaimsSetVerifier((claims, ctx) -> {})` 关闭 Nimbus 自带的 claims 校验（其默认 60 秒偏差且过期抛 `BadJwtException`），全部时间与 claims 校验交给下方 Spring 校验器 |
| JWK 来源 | 签发角色为本地公钥集；验证角色为 `AUTH_JWKS_URL`（Nimbus `JWKSourceBuilder`，缓存 + `rateLimited(30s)`，未知 `kid` 触发刷新） |
| 校验器 | `DelegatingOAuth2TokenValidator`：自定义 `ExpiryValidator`（30 秒偏差，过期时给出错误码 `token_expired`，`nbf` 等其他问题为 `invalid_token`）、`iss` 校验、`aud`（单个字符串）校验、吊销校验 |
| 吊销 | 吊销校验器查 `auth:revoked:sid:{sid}`，两种角色都执行；命中 → `invalid_token`（401 `common.unauthorized`）；Redis 出错时抛 `RevocationCheckUnavailableException`，由 `AuthenticationEntryPoint` 识别并输出 503 `common.serviceUnavailable`；写入时机与 TTL 按约定 §5.1，由 `SessionRevoker` 统一写入；未配置 `REDIS_URL` 时用进程内集合 |
| 401 输出 | `AuthenticationEntryPoint`：错误码 `token_expired` → `auth.tokenExpired`，其余 → `common.unauthorized`；都带 `WWW-Authenticate: Bearer`，携带了令牌时追加 `error="invalid_token"` |
| 公开接口 | 启动时收集标 `@PermitAll` 的 handler 生成 `PublicEndpoints` 匹配器，同时用于 `authorizeHttpRequests(permitAll)` 与自定义 `BearerTokenResolver`（匹配时返回 null），携带过期或无效令牌也按匿名处理（约定 §5.1） |
| 签发 | `JwtIssuer`：`AUTH_SIGNING_KEY`（Ed25519 PEM）→ 自定义 `JWSSigner`（JDK `Signature`）签 Nimbus `SignedJWT`；头部带 `kid`（RFC 7638 SHA-256 base64url）；claims 按约定 §5.1，`email_verified` 取签发时的值，`auth_time` 取会话的 `authenticated_at`，刷新时沿用 |
| JWKS | `JwksController`（`@NoApiPrefix`、`@Hidden`、`@RawResponse`、`@PermitAll`）：当前公钥 + `AUTH_VERIFY_KEYS`，JWK 字段按约定 §5.1，`Cache-Control: max-age=300` |
| refresh | 32 字节随机 base64url；表 `refresh_tokens` 存每次签发的 SHA-256，已轮换的保留到会话过期；轮换在事务内对当前 refresh 行 `SELECT … FOR UPDATE`，并发请求串行化；宽限期令牌对用 AES-256-GCM 加密（密钥 HKDF-SHA256(旧 refresh 明文)）后存同一行的 `grace_payload`，与轮换同一事务提交，满足约定 §5.2 的加密与原子要求，不依赖 Redis |
| refresh 判定 | 未知哈希、会话过期（`sessions.expires_at` = 登录时间 + `AUTH_REFRESH_TTL`，轮换不延长）或已吊销 → `auth.refreshTokenInvalid`；命中已轮换哈希且在 30 秒内 → 解密 `grace_payload` 返回；超过 30 秒 → 吊销会话、写吊销键、`auth.refreshTokenReused` |
| 近期登录 / 邮箱验证 | `@RequireRecentLogin`：`auth_time` 距今超过 10 分钟 → 403 `auth.reauthRequired`；`@RequireVerifiedEmail`：claim `email_verified` 为假 → 403 `auth.emailNotVerified`，供业务接口按需标注 |

`/metrics`、`/health/*`、`/openapi.json`、`/docs/**` 使用独立的 `SecurityFilterChain`（不启用资源服务器）：`/metrics` 由 `MetricsTokenFilter` 比对 `METRICS_TOKEN`，其余公开。

### 5.2 签发 / 验证两种角色（约定 §9、§10）

| 配置 | 角色 | 内容 |
|---|---|---|
| `AUTH_SIGNING_KEY` | 签发 | 约定 §11.1–§11.3、§11.5 接口、JWKS、身份表迁移（§6.3）、seed、会话清理与 `UserPurgeJob`、发布 `user.deleted` |
| `AUTH_JWKS_URL` | 验证 | 不注册 auth / users / sessions / rbac 的 controller 与 bean；不加入身份迁移；不运行 seed、会话清理、`UserPurgeJob`；文件、审计、todos 照常提供；`UserDeletedHandler` 消费 `user.deleted` 并调用各 `UserDataCleaner` |
| 两者都设置或都未设置 | 启动失败 | |

角色由 `@ConditionalOnProperty` 装配；ArchUnit 检查 `files`、`audit`、`todos` 不依赖 `auth`、`users`、`sessions`、`rbac`。

### 5.3 密码（约定 §5.4）

`Argon2PasswordEncoder(16, 32, 1, 19456, 2)`；`upgradeEncoding` 为真时登录后重哈希；账号不存在时对启动时生成的假哈希执行一次 `matches`；`Semaphore(PASSWORD_HASH_CONCURRENCY)` 限制并发；长度 8–128 用 `@CodePointLength`。

### 5.4 身份接口（约定 §11.1–§11.4）

路径、operationId、请求与响应字段均按约定，本节只列落地位置。

| 约定 | controller | 说明 |
|---|---|---|
| §11.1 | `auth/web/{EmailAuthController,SmsAuthController,ProviderAuthController,TokenController,JwksController}` | 限流按约定 §11.6 用 `@RateLimit` 标注；`auth-login-account`、`auth-mail-account` 主体为账号哈希；`auth-login-account` 与 `auth-password-verify` 只在失败时计数、成功后删除该键；`auth-refresh` 主体由 `TokenController` 查到会话后为 `s:{sid}`，查不到为 IP；`sendSmsCode` 的 `scene=bind_phone` 在 service 内要求已认证；第三方 `code` 无效 → 422 `auth.providerCodeInvalid`，调用失败 → 502 `common.badGateway` |
| §11.2 | `users/web/MeController`、`sessions/web/MySessionsController` | `deleteMe` 与无密码的 `changePassword` 标 `@RequireRecentLogin`；`changePassword` 校验 `currentPassword` 时用 `auth-password-verify` |
| §11.3 | `users/web/AdminUserController`、`rbac/web/{RoleController,PermissionController}` | `role.lastAdmin`：`updateUser`（禁用）、`deleteUser`、`deleteMe`、`setUserRoles` 在同一事务内先取 `pg_advisory_xact_lock`，再统计 active admin 并修改；`setUserRoles` 不含 `user` 时 422（§15 第 7 项），成功后吊销该用户全部会话；`listRoles` / `listPermissions` 只返回本服务（签发服务）的权限码 |
| §11.4 对象 | `users/web/UserResponse`、`sessions/web/SessionResponse`、`rbac/web/RoleResponse`、`files/web/FileResponse` | `emailVerified` ← `email_verified_at IS NOT NULL`；`hasPassword` ← `password_hash IS NOT NULL`；`avatarUrl` 由 `FileStorage` 生成签名地址；`Session.current` 比对 JWT `sid` |

### 5.5 RBAC（约定 §5.5）

- platform `security` 包定义 `Role` 枚举（`admin`、`user`）与平台权限码，三个服务相同。
- 私有权限码通过 `PermissionRegistry` 声明（权限码 + 授予的角色），只在本服务生效；`admin` 自动拥有本服务全部权限码。本服务的 `todos` 声明 `todo:read`、`todo:write`（授予 `admin`，用于管理他人的 todos）。
- `JwtAuthenticationConverter`：`roles` claim → `Role` → 本服务权限集合 → `GrantedAuthority`；controller 用 `@PreAuthorize("hasAuthority('user:read')")`。
- 不建 `roles`、`permissions`、`role_permissions` 表；用户角色存 `user_roles`，每个用户都有 `user` 行（注册、`createUser`、seed 写入，`setUserRoles` 校验，缺少时 `ValidationException.of("roles", "contains")`，见约定 §2.3）。
- 操作本人资源（me、本人 todos、上传文件）只需 JWT。

### 5.6 短信、邮箱、provider

| 项 | 做法 |
|---|---|
| 短信验证码 | 规则按约定 §11.1；Redis `{service}:sms:code:{scene}:{phone}`（码哈希、尝试次数）、`{service}:sms:cooldown:{phone}`、`{service}:sms:daily:{phone}:{yyyymmdd}`、`{service}:sms:fail:{phone}`（1 小时窗口累计失败）、`{service}:sms:lock:{phone}`（1 小时）；`SMS_MOCK_MODE` 下固定码并写日志（只在非生产允许） |
| 一次性令牌 | 有效期按约定 §11.1；`one_time_tokens` 存 SHA-256；签发同类新令牌时把旧令牌置为已用 |
| 邮件链接 | `APP_FRONTEND_URL` + `/verify-email?token=` / `/reset-password?token=`（路径在配置中可改） |
| provider | `WechatClient`（jscode2session、OAuth、getPhoneNumber）、`AlipayClient`（auth_code 换取 user_id）；微信身份按约定 §11.1：同时保存 `openid` 与 `unionid`，先按 `unionid` 再按 `(provider, openid)` 查找，命中后回填 `unionid` |

### 5.7 monorepo 共存（约定 §10）

- schema、Redis 键前缀按 §6.1、§8；`auth:`、`rl:` 键原样使用。
- `user.deleted`：`UserPurgeJob` 完成后经 `UserDeletedPublisher` 发布 CloudEvents 1.0 JSON；传输方式、键与主题名由 monorepo 配置，消费者组用 `OTEL_SERVICE_NAME`；模板默认实现只写日志（§15）。验证角色的 `UserDeletedHandler` 调用 `UserDataCleaner`，`todos` 提供实现。
- gRPC：docs/architecture.md 写明接入步骤（`spring-boot-starter-grpc-server` 与 `protobuf-maven-plugin` 由 Boot BOM 管理，proto 引用 monorepo `contracts/proto/`，鉴权复用同一个 `JwtDecoder`）；模板不含 gRPC 依赖与示例。

---

## 6. 数据模型

### 6.1 规则

- 表名复数 snake_case（每个实体 `@Table("…")` 显式指定，Spring Data JDBC 默认是单数类名），列 snake_case；主键 `id uuid DEFAULT uuidv7()`。
- 应用侧生成主键：实体 `@Id UUID id` 为 null 表示新建，`BeforeConvertCallback` 在 id 为 null 时填 UUIDv7（否则 Spring Data JDBC 对非空 id 且无 `@Version` 的实体执行 UPDATE，抛 `IncorrectUpdateSemanticsDataAccessException`）。
- 时间列 `timestamptz`，名称 `*_at`；JVM 与连接时区固定 UTC（Dockerfile `-Duser.timezone=UTC`、Hikari `connection-init-sql`），`JdbcCustomConversions` 注册 `Instant` ↔ `OffsetDateTime`（UTC）；`created_at` / `updated_at` 由审计回调填充。
- 枚举存 `text` + `CHECK`；邮箱、手机号按约定 §4 规范化后存储，`phone varchar(16)`。
- 软删除只用于 `users`；邮箱、手机号的唯一约束为部分唯一索引（`WHERE deleted_at IS NULL`），软删除即释放；第三方身份在删除事务内删除（约定 §11.3）；`UserPurgeJob` 清理完成后置空邮箱与手机号。
- 所有对象建在 `DATABASE_SCHEMA` 下（约定 §9），Flyway `spring.flyway.schemas` + `create-schemas=true` 负责创建；连接设置 `search_path`。
- 按约定 §10，`files`、`audit_logs`、`todos` 引用用户只存 `owner_id` / `actor_id`（即 `sub`），不建指向 `users` 的外键；身份表之间可以建外键。

### 6.2 表清单

| 表 | 所属迁移 | 主要列 |
|---|---|---|
| `users` | identity | `email`、`email_verified_at`、`phone`、`password_hash`（可空）、`display_name`、`avatar_file_id`、`status`（`active` / `disabled`）、`deleted_at`、`purged_at` |
| `user_roles` | identity | `user_id`、`role`（`CHECK` 为 `admin` / `user`）；主键 `(user_id, role)` |
| `user_identities` | identity | `user_id`、`provider`、`subject`（openid / 支付宝 user_id）、`union_id`（可空）；唯一 `(provider, subject)`，微信 `union_id` 部分唯一 |
| `sessions` | identity | `user_id`、`user_agent`、`ip`、`authenticated_at`、`last_active_at`、`expires_at`、`revoked_at` |
| `refresh_tokens` | identity | `session_id`、`token_hash`（唯一）、`rotated_at`、`grace_payload bytea`；随会话过期清理 |
| `one_time_tokens` | identity | `user_id`、`purpose`（`verify_email` / `reset_password`）、`token_hash`、`expires_at`、`used_at` |
| `files` | common | `owner_id`、`purpose`、`name`、`storage_key`、`content_type`、`size`、`sha256` |
| `audit_logs` | common | `actor_id`、`action`、`resource_type`、`resource_id`、`request_id`、`ip`、`metadata jsonb` |
| `todos` | common | `owner_id`、`title`、`description`、`status`（`open` / `done`）、`due_date`、`version`（乐观锁） |
| `<schema>.jobrunr_*` | JobRunr | §7 |

### 6.3 迁移与 seed

- Flyway locations：`classpath:db/migration/common` 总是加入；签发角色另加 `classpath:db/migration/identity`。版本号两个目录统一编排（common `V1`、identity `V2`、todos `V3`），角色切换时用 `outOfOrder=true` 补齐。
- 由 `APP_ROLE=migrate` 执行，之后在同一进程内对 `<DATABASE_SCHEMA>.` 前缀执行 JobRunr `DatabaseCreator`；api / worker 设 `spring.flyway.enabled=false`、`jobrunr.database.skip-create=true`。
- `APP_ROLE=seed`（仅签发角色）：非生产创建 `admin@example.com` / `user@example.com`；生产仅在 `SEED_ADMIN_EMAIL` 与 `SEED_ADMIN_PASSWORD` 都设置且无 active admin 时创建；所有用户写入 `user` 角色。

---

## 7. 文件、邮件、队列、审计、注销

| 能力 | 做法 |
|---|---|
| 文件上传 | 约定 §11.5；`spring.servlet.multipart.enabled=true`，`max-file-size` / `max-request-size` 取所有用途上限的最大值，`MaxUploadSizeExceededException` → 413 `file.tooLarge`；解析后按 `purpose` 查用途注册表 `FilePurpose`（`avatar` 内置，业务可追加），超过该用途上限 413 `file.tooLarge`，读文件头识别类型不符 422 `file.typeNotAllowed`；`BODY_LIMIT` 过滤器不作用于 `multipart/form-data` |
| 文件访问 | `File.url`：s3 为预签名 GET；local 为 `getFileContent` 签名地址（HMAC，`FILES_URL_SECRET`）。`FileContentController`（`@PermitAll`、`@RawResponse`）按约定 §11.5 校验签名，响应带 `X-Content-Type-Options: nosniff`，非图片类型带 `Content-Disposition: attachment` |
| 存储 | `FILE_STORAGE=local`（`FILES_LOCAL_DIR`）或 `s3`（`S3_*`），阿里云 OSS 走 S3 兼容 endpoint |
| 邮件 | 提交后异步投递 JobRunr 任务（模板名、收件人、语言、变量），worker 渲染 `templates/mail/{name}.html` 与 `messages` 中的主题后经 `JavaMailSender` 发送 |
| 队列 | JobRunr；`jobrunr.database.table-prefix=<DATABASE_SCHEMA>.`（前缀，不是 schema 名）；`jobrunr.jobs.default-number-of-retries=3`（默认 10）；任务参数只放 id 与少量值；`JOBS_IN_PROCESS` 为真时 api 进程内运行 background server（非生产默认） |
| 定时 | recurring job 由 worker 在启动时登记：过期会话与 refresh 记录、过期一次性令牌、`purged_at` 为空且 `deleted_at` 超过 1 小时的用户补投 `UserPurgeJob`；验证角色只登记本服务自己的任务 |
| 审计 | `@Audited(action, resourceType)` + AOP，成功响应后写 `audit_logs`（失败只记日志）；`GET /audit-logs`（`listAuditLogs`，游标分页，`audit:read`） |
| 账号注销 | `deleteMe` / `deleteUser`（约定 §11.2–§11.3）：事务内做 `role.lastAdmin` 检查（§5.4）、软删用户、删除 `user_identities`、吊销全部会话；提交后异步投递 `UserPurgeJob`：调用各 `UserDataCleaner`（files、todos）删除数据，置空邮箱与手机号，写 `purged_at`，发布 `user.deleted`；最终失败上报 Sentry |

---

## 8. 基础设施

| 能力 | 做法 |
|---|---|
| 日志 | Boot 结构化日志 + 自定义 `StructuredLogFormatter` 输出约定 §8 字段（`route` 取 `BEST_MATCHING_PATTERN_ATTRIBUTE`）；`MaskingConverter` 掩码邮箱、手机号，`Authorization` 头与令牌、密码、验证码不进入日志；`LOG_FORMAT=text` 时单行彩色 |
| 健康检查 | Actuator health groups：`liveness`（`additional-path=server:/health/live`）、`readiness`（db、redis，`server:/health/ready`，失败 503）；其余 actuator 端点不暴露 |
| 指标 | `OTEL_METRICS_EXPORTER=prometheus`（默认，标准 OTel 变量）时 Prometheus 端点映射到 `GET /metrics`（`METRICS_TOKEN` Bearer，或 `MANAGEMENT_PORT` 独立端口）；为 `otlp` 时经 OTLP 推送、不提供 `/metrics`（约定 §1）；注册 `OpenTelemetryServerRequestObservationConvention`，并开启 `management.metrics.distribution.percentiles-histogram.http.server.requests=true`；B3 测试断言 Prometheus 输出含 `http_server_request_duration_seconds_bucket` 且带约定 §8 的三个标签，不符时补自定义 convention |
| 链路 | `spring-boot-starter-opentelemetry`，`application.yml` 映射 `OTEL_SERVICE_NAME`（必填，缺失启动失败）、`OTEL_EXPORTER_OTLP_ENDPOINT`、`OTEL_EXPORTER_OTLP_PROTOCOL`、`OTEL_TRACES_SAMPLER_ARG`、`OTEL_SDK_DISABLED` |
| Sentry | `SENTRY_DSN` 设置时启用，`environment=APP_ENV`，事件 tag `request_id`，不发 PII |
| 限流 | Redis Lua GCRA，键、值、`now` 取法、主体、响应头按约定 §7；共享规则参数取约定 §11.6，代码常量，不可配置；私有规则名以 `{OTEL_SERVICE_NAME}-` 开头、键仍为 `rl:{规则名}:{主体}`，内置 `{OTEL_SERVICE_NAME}-default`（已登录按 `u:{sub}`、否则按 IP，600 次 / 分钟，突发 100），参数由 `RATE_LIMIT_DEFAULT` 覆盖；Redis 出错时共享规则 503、私有规则放行，计数器 `ratelimit.redis.errors` |
| 缓存 | Spring Cache + Redis（键前缀 `{OTEL_SERVICE_NAME}:cache:`）；未配置 `REDIS_URL` 时 `ConcurrentMapCacheManager` |
| 锁 | `LockService`：`{OTEL_SERVICE_NAME}:lock:{key}`，`SET NX PX` + Lua 比较删除 |
| 进程 | 同一镜像按 `APP_ROLE` 运行 `api` / `worker` / `migrate` / `seed`；`server.shutdown=graceful` |

---

## 9. 配置

公共变量按约定 §9。本服务特有变量：

| 变量 | 默认 | 说明 |
|---|---|---|
| `APP_ROLE` | `api` | `api` / `worker` / `migrate` / `seed` |
| `APP_PUBLIC_URL` | `http://localhost:3000` | local 存储签名地址的前缀 |
| `DATABASE_POOL_SIZE` / `WORKER_DATABASE_POOL_SIZE` | `20` / `10` | Hikari `maximumPoolSize` |
| `JOBS_IN_PROCESS` | 非生产 `true` | 生产设为 `true` 时启动失败 |
| `MANAGEMENT_PORT` | 空 | §8；导出方式读标准变量 `OTEL_METRICS_EXPORTER`（`prometheus` / `otlp`） |
| `PASSWORD_HASH_CONCURRENCY` | `2` | 约定 §5.4 |
| `RATE_LIMIT_ENABLED` / `RATE_LIMIT_DEFAULT` | `true` / `600/1m,100` | 只影响私有规则 |
| `FILE_STORAGE` / `FILES_LOCAL_DIR` / `FILES_URL_SECRET` / `FILES_URL_TTL` | `local` / `files` / — / `15m` | §7；`FILES_URL_SECRET` 在 local 存储的生产环境必填 |
| `S3_ENDPOINT` / `S3_REGION` / `S3_BUCKET` / `S3_ACCESS_KEY_ID` / `S3_SECRET_ACCESS_KEY` / `S3_FORCE_PATH_STYLE` | 空 / … / `true` | `FILE_STORAGE=s3` |
| `MAIL_HOST` / `MAIL_PORT` / `MAIL_USERNAME` / `MAIL_PASSWORD` / `MAIL_TLS` / `MAIL_FROM` | 空 / `587` / … / `starttls` / 空 | `MAIL_TLS` 为 `starttls` / `ssl` / `none`；生产必填 `MAIL_HOST`、`MAIL_FROM` |
| `SMS_ACCESS_KEY_ID` / `SMS_ACCESS_KEY_SECRET` / `SMS_SIGN_NAME` / `SMS_TEMPLATE_CODE` / `SMS_ENDPOINT` / `SMS_MOCK_MODE` | … / `dysmsapi.aliyuncs.com` / `false` | 验证码位数、有效期、冷却、上限由约定 §11.1 固定 |
| `WECHAT_MINI_APP_ID` / `WECHAT_MINI_APP_SECRET` | 空 | 都设置时启用 `wechat_miniapp` 与 `bindPhoneWithWechat` |
| `WECHAT_APP_ID` / `WECHAT_APP_SECRET` | 空 | 都设置时启用 `wechat_app` |
| `ALIPAY_APP_ID` / `ALIPAY_PRIVATE_KEY` / `ALIPAY_PUBLIC_KEY` / `ALIPAY_GATEWAY` | 空 / … / 正式网关 | 前三项设置时启用 `alipay` |
| `AUTH_ACCEPT_ALGS` | `EdDSA` | 逗号分隔，切换到 `Ed25519` 名称时临时设为 `EdDSA,Ed25519`（约定 §5.1） |
| `SEED_ADMIN_EMAIL` / `SEED_ADMIN_PASSWORD` | 空 | §6.3 |

全部为 `@ConfigurationProperties` record，绑定或校验失败启动即退出；`APP_ENV=production` 时额外要求 `REDIS_URL`、`MAIL_HOST`、`MAIL_FROM`、`CORS_ORIGINS`，Prometheus 拉取模式下要求 `METRICS_TOKEN` 或 `MANAGEMENT_PORT`，签发角色还要求 `APP_FRONTEND_URL`。

### 9.1 v1 → v2 环境变量对照

| v1 | v2 |
|---|---|
| `DATABASE_HOST` / `DATABASE_PORT` / `DATABASE_USERNAME` / `DATABASE_PASSWORD` / `DATABASE_NAME` | `DATABASE_URL`（libpq URI，§3.1 `config` 转换） |
| `DATABASE_MAX_CONNECTIONS` / `WORKER_DATABASE_MAX_CONNECTIONS` | `DATABASE_POOL_SIZE` / `WORKER_DATABASE_POOL_SIZE` |
| `DATABASE_CONNECTION_TIMEOUT_MS`、`DB_SCHEMA_OWNER` | 删除（Hikari 默认值；`DATABASE_SCHEMA`） |
| `REDIS_ENABLED` / `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` / `REDIS_DB` | `REDIS_URL` |
| `TRUST_PROXY` | `TRUSTED_PROXIES` |
| `API_PREFIX`、`METRICS_ENABLED`、`METRICS_PATH`、`HEALTH_MEMORY_HEAP_THRESHOLD_MB`、`PASSWORD_HASHER` | 删除（`METRICS_ENABLED` 由 `OTEL_METRICS_EXPORTER` 取代） |
| `APP_NAME` | `OTEL_SERVICE_NAME` |
| `APP_FALLBACK_LANGUAGE` | `APP_DEFAULT_LOCALE` |
| `FRONTEND_DOMAIN` / `BACKEND_DOMAIN` | `CORS_ORIGINS` + `APP_FRONTEND_URL` / `APP_PUBLIC_URL` |
| `SWAGGER_ENABLED` | `DOCS_ENABLED` |
| `THROTTLE_ENABLED` / `THROTTLE_TTL` / `THROTTLE_LIMIT` | `RATE_LIMIT_ENABLED` / `RATE_LIMIT_DEFAULT` |
| `AUTH_JWT_SECRET`、`AUTH_REFRESH_SECRET`、`AUTH_FORGOT_SECRET`、`AUTH_CONFIRM_EMAIL_SECRET` | `AUTH_SIGNING_KEY` + `AUTH_VERIFY_KEYS`（或验证角色的 `AUTH_JWKS_URL`）；`AUTH_ISSUER`、`AUTH_AUDIENCE` 新增 |
| `AUTH_JWT_TOKEN_EXPIRES_IN` / `AUTH_REFRESH_TOKEN_EXPIRES_IN` | `AUTH_ACCESS_TTL` / `AUTH_REFRESH_TTL` |
| `AUTH_FORGOT_TOKEN_EXPIRES_IN` / `AUTH_CONFIRM_EMAIL_TOKEN_EXPIRES_IN` | 删除（约定 §11.1 固定） |
| `LOG_PRETTY_PRINT` | `LOG_FORMAT` |
| `OTEL_ENABLED` | `OTEL_SDK_DISABLED` |
| `MAIL_USER` | `MAIL_USERNAME` |
| `MAIL_DEFAULT_EMAIL` / `MAIL_DEFAULT_NAME` | `MAIL_FROM`（`Name <addr>`） |
| `MAIL_IGNORE_TLS` / `MAIL_SECURE` / `MAIL_REQUIRE_TLS` | `MAIL_TLS` |
| `FILE_DRIVER` | `FILE_STORAGE`（`s3-presigned` 删除） |
| `ACCESS_KEY_ID` / `SECRET_ACCESS_KEY` / `AWS_DEFAULT_S3_BUCKET` / `AWS_S3_REGION` / `AWS_S3_ENDPOINT` / `AWS_S3_FORCE_PATH_STYLE` | `S3_ACCESS_KEY_ID` / `S3_SECRET_ACCESS_KEY` / `S3_BUCKET` / `S3_REGION` / `S3_ENDPOINT` / `S3_FORCE_PATH_STYLE` |
| `FILE_IMAGE_MAX_SIZE` 等 6 个 `FILE_*_MAX_SIZE` | 删除（用途上限在 `FilePurpose` 中声明） |
| `SMS_CODE_LENGTH` / `SMS_CODE_EXPIRES` / `SMS_RESEND_INTERVAL` / `SMS_MAX_ATTEMPTS` | 删除（约定 §11.1 固定） |
| `WECHAT_MINI_PROGRAM_STATE` / `WECHAT_SUBSCRIBE_ORDER_PAID_TEMPLATE_ID` / `WECHAT_SUBSCRIBE_ORDER_PAID_FIELDS` | 删除 |
| `ALIPAY_SIGN_TYPE` / `ALIPAY_CHARSET` / `ALIPAY_SANDBOX` | 删除（固定 RSA2 / UTF-8；沙箱用 `ALIPAY_GATEWAY`） |
| `JOBS_IN_PROCESS`、`PASSWORD_HASH_CONCURRENCY`、`METRICS_TOKEN`、`LOG_LEVEL`、`SEED_*`、`SMS_*`（其余）、`WECHAT_*_APP_*`、`ALIPAY_APP_ID` / `ALIPAY_PRIVATE_KEY` / `ALIPAY_GATEWAY`、`MAIL_HOST` / `MAIL_PORT` / `MAIL_PASSWORD`、`SENTRY_DSN`、`OTEL_EXPORTER_OTLP_ENDPOINT`、`APP_ENV`、`APP_PORT` | 保留 |

---

## 10. 工程配置

| 项 | 做法 |
|---|---|
| 版本 | `${revision}` + flatten；Boot BOM 优先，非 Boot 依赖在根 pom `<properties>` 集中 |
| enforcer | `requireJavaVersion [25,)`、`requireMavenVersion 3.9`、`dependencyConvergence`、`bannedDependencies`（`org.dromara`、`cn.hutool`、`cn.dev33`、`com.baomidou`、`org.mybatis`、`org.openapitools`） |
| 编译 | `release=25`、`-parameters`；Error Prone + NullAway（JSpecify 模式） |
| 格式 / 静态检查 | Spotless + palantir；Checkstyle 只做注释禁用词与测试名规则 |
| 测试 | surefire `*Test`、failsafe `*IT`；JaCoCo 聚合，`-Pci` 行 ≥ 80%、分支 ≥ 70%；`ci/test-floor.properties` 见 §11 |
| Git 钩子 | prek：pre-commit（spotless、typos、gitleaks、check-yaml/json/xml、注释禁用词）、commit-msg（conventional commits）、pre-push（`make check`） |
| 密钥扫描 | 测试用 Ed25519 密钥在测试运行时生成，不入库；`.gitleaks.toml` 的 allowlist 删除 md5 与 HS256 测试密钥条目，`.env.example` 中的开发用 PEM 占位值列入 allowlist |
| Makefile | 保留 `help`、`install`、`infra`、`dev`、`migrate`、`seed`、`fmt`、`lint`、`hadolint`、`workflow-lint`、`type-check`、`check`、`test`、`it`、`test-ci`、`migrations`、`vuln`、`gitleaks`、`security`、`build`、`docker-build`、`image-scan`、`test-e2e`、`e2e-up`、`e2e-down`、`e2e`、`module`、`ci`、`clean`；删除 `test-contract`、`test-parity`、`openapi-sync`、`openapi-copy`、`nestjs-up`、`nestjs-down`；新增 `openapi`（导出并覆盖 `openapi/openapi.json`）、`openapi-check`；`ci` = lint hadolint workflow-lint type-check test-ci openapi-check migrations security build image-scan e2e |
| 镜像 | 多阶段 Dockerfile：先 COPY 根 pom 与 reactor 内每个模块的 pom（Maven 解析 reactor 需要全部子模块 pom）并 `dependency:go-offline`，再 COPY `template-platform`、`template-app` 源码；`.dockerignore` 放行同一组文件；layered jar；`eclipse-temurin:25.0.5_8-jre-noble`；非 root；`-Duser.timezone=UTC`；删除 `HEALTH_MEMORY_HEAP_THRESHOLD_MB`；`HealthProbe` 探 `/health/ready`。reactor 模块增减时（B3 移出 generator、B5 加回）Dockerfile、`.dockerignore`、`coverage-report/pom.xml` 同批修改 |

---

## 11. 测试策略

| 层 | 内容 | 命令 / CI job |
|---|---|---|
| 单元 | service（mock 仓库）、GCRA 计算、IP 解析、错误与校验映射、EdDSA 签发 / 验签 / JWK 选择 / 过期与偏差、refresh 状态机、日志格式化与掩码、libpq URI 转换、内容类型识别 | `make test` / test |
| 架构 | ArchUnit：分层、包无环、operationId、每个 handler 有 `@PermitAll` 或 `@PreAuthorize`、角色隔离（§5.2）、`@Table` 必填、禁止字段注入 / `System.out` / `@Value`、禁止依赖 MyBatis / Hutool | `make test` / test |
| 集成 | `@SpringBootTest` + MockMvcTester / RestTestClient；Testcontainers Postgres 18、Redis、MinIO、GreenMail；模板库（迁移 + seed）克隆为每个上下文的独立库；platform 的行为用测试专用 controller 覆盖 | `make it` / test |
| 约定一致性 | 集成测试中的一组，按约定章节组织：§1 路由与 405、运维端点与 `/openapi.json` 不包信封；§2 信封、每个错误码、401 头、403 与匿名 401、校验映射（含绑定、类型强转、码点长度）；§3 分页与非法 sort / cursor；§4 时间与规范化；§5 claims（`email_verified`、`auth_time`）、JWKS 字段、公开接口忽略无效令牌、吊销写入时机与 Redis 故障 503、refresh 宽限期与重用、会话最长期限、近期登录；§6 请求头、幂等（含 5xx 不缓存）、CORS；§7 Redis 键与 TAT、响应头、Redis 故障行为；§8 日志字段与掩码、指标名与 `_bucket`；§11 每个接口的路径、operationId、状态码与字段集合，`role.lastAdmin` 并发；§11.6 规则参数 | `make it` / test |
| 验证角色 | 另起只配 `AUTH_JWKS_URL` 的上下文：用签发上下文的 JWKS 验证令牌、未知 `kid` 刷新节流、吊销键生效、§11.1–§11.3 未挂载、身份表未迁移、`user.deleted` 清理 | `make it` / test |
| OpenAPI 导出比对 | `OpenApiExportIT` 请求 `/openapi.json`，规范化（键排序、缩进）后与 `openapi/openapi.json` 比较；`make openapi` 覆盖写入 | `make openapi-check` / openapi |
| 迁移 | 空库 migrate → validate → clean → migrate，在 `public` 与非默认 `DATABASE_SCHEMA` 下各跑一次，签发与验证两种 location 组合各跑一次 | `make migrations` / migrations |
| E2E | compose 起 migrate → seed → api + worker + Mailpit + MinIO，黑盒走注册 → 邮件验证 → 登录 → 刷新 → 上传头像 → 注销（B5 起加 todos CRUD） | `make e2e` / e2e |

约定：不跳过 Testcontainers；测试名只陈述行为；时间注入 `Clock`。

测试数量下限：v1 的 unit=5050 主要来自被删除的 oracle 用例。删除被测代码的批次（B1、B3）在同一批次内按删除后的实际数量重设下限，并在汇报与提交说明中列出删除的测试类；CLAUDE.md 的「不得降低下限」改为「不得为让 CI 通过而降低下限，随被测代码一起删除的测试除外」。

---

## 12. CI / CD

| workflow | 内容 |
|---|---|
| check.yml | lint、workflow-lint、type-check、test（单元 + 架构 + 集成 + 覆盖率与数量门禁）、openapi（导出比对，B3 起）、migrations、security（Trivy fs、gitleaks、SBOM）、build（jar + `APP_ROLE=migrate` 冒烟）、image-scan、e2e；删除 contract（B3）、parity（B1） |
| deploy.yml | 保留；健康检查路径与环境变量同步（B3） |
| cleanup-registry.yml | 保留 |
| drift.yml | 删除（B1） |

---

## 13. 从 v1 迁移的重构清单

路径省略前缀：`common/` = `template-common/template-common-*/src/main/java/.../common/`，`app/` = `template-app/src/main/java/tech/xingyunqi/template/`，`app-test/` = `template-app/src/test/java/tech/xingyunqi/`。每项后的批次号见 §14。

### 13.1 删除

| 位置 | 对象 | 批 |
|---|---|---|
| 根目录与 openapi | `openapi/SOURCE`；`openapi/codegen-overlay.yaml` 中的 `getAppInfo` 条目 | B1 |
| | `openapi/{nestjs-baseline.json,validation.json,nest_handlers.json,scope.yaml,codegen-overlay.yaml}`（overlay 是 `template-contract` 的构建输入，随其一起删除）、`db/nestjs-schema.sql` | B3 |
| Maven 模块 | `tests/parity/`（模块与根 pom 中的 `parity` profile） | B1 |
| | `template-contract/`、`template-views/`、`tools/openapi-tools/` | B3 |
| 非模块目录 | `tests/fixtures/nestjs_mail/`（`MailComposerTest` 的 golden 比对同批改为显式断言） | B1 |
| | `tests/contract/`（fixtures） | B3 |
| scripts | `openapi-sync.sh`、`openapi-copy.sh`、`gen_validation_cases.py`、`gen_nest_handlers.py`、`nestjs-ref.sh`、`nestjs/` | B1 |
| | `schema_snapshot.py`（B1 保留，`scripts/migrations.sh` 与 `SchemaSnapshotIT` 仍使用） | B3 |
| CI | `.github/workflows/drift.yml`；check.yml 的 parity job；Makefile 的 `test-parity`、`openapi-sync`、`openapi-copy`、`nestjs-up`、`nestjs-down` | B1 |
| | check.yml 的 contract job；Makefile 的 `test-contract` | B3 |
| common-web | `validation/`（`ClassValidatorEngine`、`Constraints`、`Functions`、`Metadata`、`ParamType`、`ValidatorJs`、`Js`、`JsRegex`、`JsJson`、`JsDate`、`JsError`、`JsValue`、`ValidationFailedException`）、`ExpressRoutingFilter`、`CatchAllFilter`、`ExpressContentType`、`JsonBodyFilter`、`JsonResponses`、`ApiPrefixHandlerMapping`、`VoidEnvelopeReturnValueHandler`、`DocsController`、`JsonErrorReportValve`、`SecurityHeadersFilter`、`CorsFilter`、`UriComponent`、`Routes`、`IdPathVariableResolver`、`InvalidId`、`ValidatedBodyArgumentResolver`、`ValidatedQuery`、`ErrorTranslator`、`MetricsProperties`、路由注解（`PublicEndpoint`、`AuthenticatedOnly`、`OptionalAuth`、`RefreshTokenAuth`、`MonitoringToken`、`PermissionsGuarded`、`RequirePermissions`、`RequireAnyPermission`、`SkipThrottle`） | B3 |
| common-json | `JsCompatibleModule`、`JsNumbers`、`JsStrings` | B3 |
| common-core | `UniqueConstraints`、`HttpStatusNames`、`BusinessErrors` | B3 |
| | `AlertReporter`、`AlertLevel`；common-redis `RateLimiter` 的降级告警（保留 error 日志与回落计数） | B1 |
| common-oss | `FileDriver.S3_PRESIGNED`、`FileStorage.presignedPutUrl`（S3 直传随 `FilesS3PresignedController` 删除） | B1 |
| template-views | `FeedbackView`、`NotificationView`、`CheckFavoriteResponseView`、`ToggleFavoriteResponseView` 及 `template-contract/pom.xml` 中对应的 `schemaMappings` | B1 |
| common-security | `Jwt`、`Ms`、`Claims`、`RouteAuthInterceptor`、`RouteAuth`、`AccessTokenValidator`、`RefreshPrincipal`、`AuthContext`、`PermissionResolver` | B3 |
| common-mybatis | 整个模块（`WriteTransaction`、`WriteTransactionInterceptor`、`WriteTransactions`、`AfterCommit`、`MybatisAutoConfiguration`、`DatabaseProperties`）；其中的 `spring-boot-starter-flyway`、`flyway-database-postgresql`、`spring-boot-starter-jdbc` 依赖迁到 `template-app/pom.xml` | B3 |
| common-observability | `MetricsEndpoint`、`PromText`、`MetricFamily`、`AppMetrics`、`HttpMetricsFilter` | B3 |
| common-redis | `Cache`、`RedisCache`、`MemoryCache`、`MeteredCache` | B3 |
| common-oss | `FileDriver`、`ConditionalOnFileDriver`、`OnFileDriverCondition` | B3 |
| common-mail | `MailTemplates`、`MailTransport`、`OutgoingMail`、`MailProperties`、`SmtpMailTransport`（由 `spring-boot-starter-mail` 取代） | B3 |
| common 测试 | `ValidationCasesTest`、`ClassValidatorEngineLoadTest`、`ValidatorJsTest`、`RepoFiles`、`ApiPrefixHandlerMappingTest`、`JwtTest`、`MsTest`、`RouteAuthTest`、`MonitoringTokenTest`、`AppMetricsTest`、`HttpMetricsFilterTest`、`MailTemplatesTest`、`SmtpMailTransportTest`、`AfterCommitTest`、`DatabasePropertiesTest`、`FileDriverConfigTest`、`src/test/resources/mail-templates/probe.hbs` | B3 |
| app/modules | `regions`、`addresses`、`favorites`、`feedbacks`、`consents`、`appprofile`、`notifications`、`config`、`home`（含各 `*AccountCleaner`）；`home` 中仍在 scope 内的 `simpleHealthCheck`（`GET /api/health`）移到 `infrastructure/health/web/SimpleHealthController`；`AuthService` 等对通知设置的初始化、`CleanupTasks` 的已读通知清理、`Seeder` 的地区与 `config` 种子数据 | B1 |
| app/infrastructure | `alerting/`；`accountcleanup/{AccountCleanupCompensationTask,AccountCleanupAlerts,AccountCleanupService,web/AdminAccountCleanupController}`、`AccountCleanupMapper.findPendingUserIds`（清理失败改为 error 日志）；`health/ExternalApiProbe` 与 `HealthIndicators` 的微信 / 支付宝检查项；`files/web/{FilesS3PresignedController,PresignedFileResponse}` 与 `FileUploads.uploadPresigned` | B1 |
| | `accountcleanup/{AccountCleanupMapper,AccountCleanupException}`；`throttler/{ThrottleGuard,ThrottlerProperties,ThrottlerConfiguration}`；`metrics/DatabaseMetricsInterceptor`；`health/{HealthController,SimpleHealthController,HealthIndicators,HeapUsage,HealthProperties}`；`queue/{JobLimiter,JobYieldException}`；`files/web/{FilesS3Controller,QueryString}`；`files/upload/`（`MultipartReceiver`、`PartHeaders`、`Disposition`、`MediaType`、`Tokens`、`ReceivedFile`、`FileSink`、`LocalFileSink`、`S3FileSink`）；`files/{FileReferences,UploadLimits}` | B3 |
| app/core 与其他 | `WechatClient` 订阅消息与 `WechatProperties` 的小程序版本、订阅模板配置（`WECHAT_MINI_PROGRAM_STATE`、`WECHAT_SUBSCRIBE_ORDER_PAID_*` 同批从 `application.yml`、`.env.example`、`docker/.env.ecs.example` 删除） | B1 |
| | `users/domain/{CreatedRelations,NamedRef,Patch,Photo,SortItem}`；`permissions/{RoleIds,StatusIds,persistence/}`；全部 `persistence/*Mapper`；`PhoneAuthService`；`SocialAuthService` 中的微信手机号登录；`cli/{SchemaCheck,SchemaProperties}`；`config/IntegrationPropertiesConfiguration`（改用 `@ConfigurationPropertiesScan`） | B3 |
| 资源 | `seed/region-data.json` | B1 |
| | `i18n/{en,zh}/*.json`、`mail-templates/*.hbs`、`db/migration/V1__init.sql`；`template-app/pom.xml` 中复制基线、`validation.json`、`nest_handlers.json`、`db/nestjs-schema.sql` 的 `<resource>` 段 | B3 |
| app 测试 | `modules/`（全部）、`AlertingIT`、`files/{FilesS3PresignedIT,FilesS3PresignedThrottleKeysIT}`、`health/ExternalApiProbeTest`、`wechat/{WechatSubscribeMessageTest,WechatPropertiesTest}`；以 `GET /` 作公开限流路由的测试（`ThrottleIT`、`ThrottleFallbackIT`、`HttpContractIT`、`TomcatContractIT`、`MetricsIT`、`MetricsSettingsIT`）改用 `GET /api/health`；`ModuleGeneratorTest` 的 scaffold 样本由 Config / Regions 改为 Health / Users / Auth | B1 |
| | `contracttest/{AuditProbeController,ContractTestController}`、`contract/{OpenApiContractIT,SchemaSnapshotIT,RepoRoot}`、`http/{HttpContractIT,TomcatContractIT}`、`PhoneAuthIT`、`PhoneAuthThrottleIT`、`RedisCacheIT`、`MetricsSettingsIT`、`files/{FilesS3ThrottleKeysIT,ThrottleKeysTestBase,upload/MultipartReceiverTest}`、`throttler/{ThrottleGuardTest,ThrottlerPropertiesTest}`、`metrics/DatabaseMetricsInterceptorTest`、`health/{HeapUsageTest,HealthPropertiesTest}`、`queue/JobLimiterTest`、`cli/SchemaPropertiesTest`、`support/Prometheus`、`tests/e2e/AccountCleanupIT`；测试依赖 `jackson-dataformat-yaml` | B3 |
| 依赖 | openapi-generator、MyBatis-Plus、Handlebars、commons-fileupload2 | B3 |
| docs | `docs/contract.md`（B1 由 `UPDATE_CONTRACT_DOC=1 make test-contract` 重新生成，B3 删除） | B3 |
| 其他 | `NOTICE` 中的 RuoYi 署名（无借鉴代码）及 README 中指向它的一句 | B1 |

`files/`（本地上传目录）已被 `.gitignore` 忽略，不在仓库中，不列入。

规模：约 230 个主代码 / 测试类、约 25 个非代码文件。

### 13.2 改写

| 位置 | 改写为 | 批 |
|---|---|---|
| `app-test/.../contract/OpenApiContractIT` | 删除 `sharedArtifactsMatchFastapi` 并从 `SHARED_ARTIFACTS` 移除已删除的文件；`scope.yaml` 删去 B1 移除的 operationId 后重生成 `docs/contract.md` | B1 |
| template-common 其余类 | 迁入 `template-platform`（§3.1）并按约定重写：`ApiResponse`、`ApiResponseAdvice`、`RawResponse`、`GlobalExceptionHandler`、`ErrorBody`（→ `ApiErrorBody`）、`ErrorResponseWriter`（→ `ErrorWriter`）、`RequestContextFilter`（→ `RequestIdFilter`）、`AcceptLanguage`、`I18n`、`RequestLanguage`、`Pagination`、`ClientInfo`、`CurrentRequest`、`Throttle`（→ `@RateLimit`）、`AppProperties`、`WebAutoConfiguration`、`JsonAutoConfiguration`、`BusinessException` / `HttpStatusException` / `TooManyRequestsException`（→ `AppException` + `ErrorCode`）、`PasswordHasher`、`AuthProperties`、`AuthPrincipal`、`SecurityAutoConfiguration`、`Gcra`、`MemoryGcra`、`RateLimiter`、`LockService`、`RedisAutoConfiguration`、`ObservabilityEnvironment`、`RequestLoggingFilter`、`ObservabilityAutoConfiguration`、`FileStorage`、`FileStorageProperties`、`LocalFileStorage`、`S3FileStorage`、`OssAutoConfiguration`、`LoggingMailTransport`（→ 未配置 SMTP 时的日志发送器）、`MailAutoConfiguration` | B2（新建）/ B3（删旧） |
| common 测试 | `PasswordHasherTest`、`LockServiceTest`、`S3FileStorageTest`、`LocalFileStorageTest`、`RequestLoggingFilterTest`、`ObservabilityEnvironmentTest`、`RateLimiterTest`、`MemoryGcraTest`、`GcraTest`、`PaginationTest` 迁入 platform 并按新行为改写 | B2 |
| app/core/auth | `AuthService`、`SmsCodeVerifier`、`SessionAccessValidator`（→ 吊销校验器）、`SocialAuthService`（→ `provider/`）、`web/*`：按约定 §11.1 与 §5.4 | B3 |
| app/core/{users,session,permissions} | `users`、`sessions`、`rbac` 包：`User`、`UserInput`、`UsersService`、`UserRepository`、`SessionService`、`SessionRepository`、`PermissionService`、`Permission`（平台部分迁入 platform）、`web/*`；Spring Data JDBC 实体与仓库 | B3 |
| app/infrastructure/accountcleanup | `AccountCleanupService` / `Job` / `JobHandler` / `Producer` / `Runner` → `users/UserPurgeJob`；`AccountDataCleaner` → platform `UserDataCleaner`；`UsersAccountCleaner`、`FilesAccountCleaner` 改为实现 | B3 |
| app/infrastructure/files | `FilesService`、`FilePurpose`、`FileRecord`、`FileMapper`（→ 仓库）、`FileErrors`、`FilesProperties`、`FileUrls`、`web/{FilesController,FilesLocalController（→ FileContentController）,FileUploads,FileViews,SendFile}`：按约定 §11.5 与 §7 | B3 |
| app/infrastructure/{audit,queue,scheduler,throttler} | `audit/*`（Mapper → 仓库）；`queue/{JobQueue,JobRunrConfiguration,JobStorage,QueueJobFilter}` → `jobs/`（`JobStorage` 改为 `<DATABASE_SCHEMA>.` 前缀）；`scheduler/{CleanupTasks,RecurringJobs,CleanupMapper}` → `jobs/`；`throttler/ClientIps` → platform | B3 |
| app/integrations | `mail/*`（Thymeleaf + JobRunr）；`sms/{AliyunSmsProvider,SmsCodes,SmsCodeType,SmsProperties,PhoneMask}`（`SmsCodeType` 改为 `login` / `bind_phone`）；`wechat/{WechatClient,WechatProperties}`；`alipay/*`；`http/OutboundHttp`（错误映射 `common.badGateway`） | B3 |
| app/cli、config | `AppRole`、`Seeder`、`CliCommands`、`CliConfiguration`、`SeedProperties`；`ClockConfiguration` | B3 |
| 资源 | `application.yml`、`messages_{zh,en}.properties`、`templates/mail/*.html`、`db/migration/{common,identity}/*.sql`、`seed/seed.json` | B3 |
| app 测试 | `ApplicationSmokeIT`、`ArchitectureTest`、`support/{TestDatabase,TestcontainersConfiguration,TestMinio,StubServer}`、`auth/{AuthIT,AuthApi,UsersIT}`、`infrastructure/{ThrottleIT,ThrottleFallbackIT,AuditIT,MetricsIT,HealthIT,HealthFailureIT,BackgroundJobsIT,RedisInfrastructureIT,AccountCleanupIT→UserPurgeIT}`、`files/{FilesIT,FilesS3IT,FileSizeLimitsIT,FileUploadBodies,FilePurposeTest,web/SendFileTest}`、`throttler/ClientIpsTest`、`audit/AuditServiceTest`、`queue/{JobRunrConfigurationTest,QueueJobFilterTest}`、`integrations/*`、`core/{auth/SocialAuthServiceTest,users/UsersServiceTest}`、`cli/{AppRoleTest,CliCommandsTest,CliCommandsIT,SeederTest}` | B3 |
| tests/e2e | `E2e`、`UserJourneyIT`、`ProbesIT`（新路径、信封、健康检查） | B3 |
| tools/generator | `ModuleGenerator`、`Stubs` 与 FreeMarker 模板改为 §3.3 形态（不再读 `nestjs-baseline.json` / `scope.yaml`、不再依赖 `template-contract`）；`ModuleGeneratorTest` | B5 |
| 构建 | 根 `pom.xml`（模块、依赖、enforcer、profiles；B1 在 Spotless markdown 中排除 `docs/platform-conventions.md`，避免格式化改写三仓库同步文件）、`template-app/pom.xml`（Flyway 依赖、`<resources>`、测试依赖）、`coverage-report/pom.xml`、`tools/generator/pom.xml`、`Dockerfile`、`.dockerignore`、`ci/test-floor.properties`、`ci/flyway/pom.xml` 与 `scripts/migrations.sh`（schema 参数化、删除快照比对与写死的 `public`） | B1（parity 部分）/ B2（加 platform）/ B3 / B5（generator 回 reactor） |
| 工程文件 | `Makefile`；`.github/workflows/check.yml`；`.pre-commit-config.yaml`（`check-added-large-files`、`end-of-file-fixer`、`trailing-whitespace` 的 exclude 去掉 nestjs 产物）；`.gitattributes`（删除 `db/*.sql`、`tests/contract/fixtures`、`*.hbs`、`nestjs_mail` 规则）；`_typos.toml`（删除 nestjs 相关排除）；`.gitleaks.toml`（§10） | B1（parity、nestjs 脚本相关）/ B3 |
| bench | `scripts/bench/run.sh`（删除 nestjs 参照服务与 `openapi/SOURCE` 依赖） | B1 |
| | `scripts/bench/auth.js`（新路径）、`docs/benchmark.md`（重测后重写） | B6 |
| 环境与部署 | `.env.example`、`docker/.env.ecs.example`、`docker/docker-compose.{base,ci,dev,ecs,test,postgres,redis}.yaml`（§9.1 变量、`/health/ready`、MinIO、`DATABASE_SCHEMA`）、`docker/infra.compose.yaml`、`docker/HealthProbe.java`、`deploy/manage.sh`（`HEALTH_URL`）、`.github/workflows/deploy.yml` | B3 |
| CLAUDE.md（`AGENTS.md` 为其符号链接，不单独修改） | B1：删除「与 nestjs 契约一致」描述与「契约：spec-first」中共享产物同步、parity 相关规则；写明对外行为以约定为准、方案见 v2；测试下限规则按 §11 调整。B3：分层、架构决策（Spring Security、Spring Data JDBC、springdoc、EdDSA）、禁止事项（删除 `@WriteTransaction`、按 spec 状态码相关条目；加入「OpenAPI 变更须同时提交 `openapi/openapi.json`」）、Makefile 表。B6：收尾核对 | B1 / B3 / B6 |
| README.md、docs | README（对接方式、功能、目录结构、测试分层、Make 目标）；`architecture.md`（模块、请求链路、两种角色、gRPC 接入）、`auth.md`（引用约定 §5、§11，只写实现与配置）、`database.md`（表清单、schema、迁移 location、seed）、`testing.md`（约定一致性与导出比对）、`cli.md`、`deploy.md` | B6 |

规模：约 120 个类、约 40 个非代码文件。

### 13.3 保留

| 对象 |
|---|
| `.mvn/`、`mvnw*`、flatten、Spotless、Error Prone + NullAway、Checkstyle 规则（`config/checkstyle/`）、`ci/CiGate.java` |
| `scripts/check-commit-msg.sh`、`scripts/spotless-apply.sh`、`.editorconfig`、`.vscode/`、`.github/{renovate.json5,zizmor.yml}`、`.github/workflows/cleanup-registry.yml`、`deploy/manage.sh` 命令集 |
| `LICENSE` |
| `docs/platform-conventions.md`（三仓库同步文件，不单独修改） |

---

## 14. 实施阶段

每批结束时 `make check`、`make it` 通过，check.yml 全部 job 绿；删除或增加 reactor 模块的批次同时修改 Dockerfile、`.dockerignore`、`coverage-report/pom.xml`。

| 批 | 内容 | 验收 |
|---|---|---|
| **B1 收缩** | 按 §13 标 B1 的条目：删除业务模块、告警、注销补偿接口、home、config、S3 直传、外部探测、订阅消息及相应测试；表暂留在 `V1__init.sql`，`db/nestjs-schema.sql` 与 `scripts/schema_snapshot.py` 保留，使 `SchemaSnapshotIT` 与 `scripts/migrations.sh` 继续通过；删除 parity 模块与根 pom `parity` profile、drift.yml、nestjs 同步脚本；改 `OpenApiContractIT` 的共享产物检查并重生成 `docs/contract.md`；bench 脚本去掉 nestjs；重设测试下限；**更新 CLAUDE.md** | 剩余接口的 v1 测试与 E2E 通过；CI 无 parity / drift |
| **B2 平台模块** | 新建 `template-platform` 并加入 reactor、coverage-report、Dockerfile、`.dockerignore`：§3.1 全部包与测试（含幂等、限流、错误写出器的测试专用 controller）；app 暂不接入 | platform 单元与集成测试、覆盖率门禁 |
| **B3 签发服务切换** | app 接入 platform；Spring Security + EdDSA；Spring Data JDBC 与新迁移（common + identity）；约定 §11.1–§11.5 全部接口；审计、JobRunr（schema 前缀）、邮件、注销与 `UserPurgeJob`；同批删除 §13 标 B3 的条目（含 `template-contract`、`template-views`、`tools/openapi-tools`、`template-common/*`、基线文件、`db/nestjs-schema.sql`、`schema_snapshot.py`）；generator 暂移出 reactor；同批改写环境变量、compose、`.env.example`、`docker/.env.ecs.example`、`HealthProbe`、manage.sh、deploy.yml、E2E、check.yml（加 openapi job、删 contract job）；`openapi/openapi.json` 入库；重设测试下限；CLAUDE.md 同步 | 约定一致性测试（幂等以 B2 测试 controller 为准，验证角色项留到 B4）；`make openapi-check`、`make migrations`（签发组合、`public`）、`make docker-build`、`make e2e` |
| **B4 验证角色与共存** | 验证角色装配与 JWKS 刷新节流、迁移 location 按角色、`user.deleted` 发布 / 消费入口、非默认 `DATABASE_SCHEMA` | 验证角色集成测试；两种 location × 两种 schema 的迁移校验 |
| **B5 示例与生成器** | `todos`（分页、游标、排序、幂等、私有权限码、审计、`UserDataCleaner`）；generator 重写并回到 reactor（同步 Dockerfile、`.dockerignore`、coverage-report）；E2E 加 todos | `make module NAME=demo` 生成后编译与测试通过；`make e2e` |
| **B6 交付** | bench 与 `docs/benchmark.md` 重测；README、docs 按 §13.2；CLAUDE.md 收尾核对 | CI 全绿 |

B3 是不可再拆的切换批：web 层、持久层、认证、环境变量与部署文件同时依赖旧模块，分开切换会让中间状态无法编译或 E2E 失败。批内按「platform 接入 → 迁移与仓库 → 认证 → 其余模块 → 部署文件与 E2E → 删除旧模块」顺序推进，每步本地编译通过。

---

## 15. 待决策

| # | 问题 | 建议 |
|---|---|---|
| 1 | 持久层 | Spring Data JDBC；备选 jOOQ 3.21（Boot 管理 3.21.9），类型安全最好，代价是基于 Flyway DDL 的代码生成 |
| 2 | `user.deleted` 的默认传输 | 模板只提供发布接口与日志实现；备选内置 Postgres outbox 表 + JobRunr 投递，接 monorepo 的消息系统时替换投递端 |
| 3 | OTel 接入 | `spring-boot-starter-opentelemetry` + 环境变量映射；备选 OTel Java agent（原生读取全部 `OTEL_*`，但增加镜像体积与启动参数） |
| 4 | 是否提供 S3 预签名直传扩展接口 | 不提供；需要时作为可选模块加回 |
| 5 | 跨语言黑盒一致性测试是否共享 | 先在各仓库内实现；稳定后评估抽到 monorepo 共用的 HTTP 用例 |
| 6 | JDK 25 AOT cache | 已评估：启动快约 1.5 s（23%），不写入 Dockerfile，数据与理由见 [docs/benchmark.md](docs/benchmark.md#jdk-25-aot-cache-评估) |

---

## 16. 风险

| 风险 | 应对 |
|---|---|
| 1. EdDSA 需自定义 `JWSKeySelector`、`JWSVerifierFactory`、`JWSSigner` 并关闭 Nimbus claims 校验，Spring Security 或 Nimbus 升级可能改变扩展点 | 自定义部分集中在 platform `security` 包；单元测试覆盖拒绝非 EdDSA / 非 Ed25519 / 缺 `kid` / 未知 `kid`、30 秒偏差、过期错误码；Renovate 升级时跑约定 §5 一致性测试 |
| 2. springdoc 输出不稳定（schema 顺序、泛型信封命名）导致导出比对误报 | 规范化后比较；信封与错误 schema 由 `OpenApiCustomizer` 显式命名 |
| 3. Bean Validation 与约定 §2.3 规则映射遗漏；Jackson 类型错误只能报第一处 | 未映射注解与字符串 `@Size` 启动失败；约定允许请求体解码阶段只报第一个 |
| 4. `OpenTelemetryServerRequestObservationConvention` 的 Prometheus 名称或标签与约定 §8 不符 | B3 测试断言输出；不符时自定义 convention |
| 5. B3 改动面大 | 批内分步编译；B2 先完成并测试 platform；B3 结束前跑完整约定一致性测试与 E2E |
| 6. JobRunr 表放在服务 schema 下（前缀含 schema 名） | 迁移测试覆盖 `public` 与非默认 schema |
| 7. 提交后异步投递在进程崩溃时丢失 | `UserPurgeJob` 有 recurring 补投；邮件丢失可由用户重发（`resendVerificationEmail`、`forgotPassword`） |
| 8. 虚拟线程下连接池成为瓶颈 | 保持「同一线程一个连接」；B6 重新压测 |

---

## 附：版本核对来源（2026-11-17）

- Maven Central `maven-metadata.xml`：spring-boot 4.1.2（最新预览 4.2.0-RC2）、spring-data-jdbc 4.1.2、spring-security-core 7.1.2（7.2.0-RC1）、springdoc-openapi-starter-webmvc-api / webmvc-scalar 3.2.0（父 pom 为 spring-boot-starter-parent 4.1.2）、jooq 3.21.10、mybatis-plus 3.5.18、jobrunr / jobrunr-spring-boot-4-starter 9.0.5、flyway-core 13.12.2、sentry-spring-boot-4-starter 8.65.0、error_prone_core 2.52.0、nullaway 0.14.4、archunit 1.5.1、testcontainers 2.0.5、awssdk bom 2.59.3、java-uuid-generator 5.2.0、openapi-generator-maven-plugin 7.27.0、spotless-maven-plugin 3.11.0、palantir-java-format 2.103.0、jacoco 0.8.16、checkstyle 14.4.0、bcprov-jdk18on 1.87、jspecify 1.0.1、handlebars 4.5.8、postgresql 42.7.14、nimbus-jose-jwt 10.10、greenmail 2.1.15、cyclonedx-maven-plugin 2.9.3、apache-maven 3.10.1（4.0.0-rc-7）
- `spring-security-oauth2-jose-7.1.2.pom`：nimbus-jose-jwt 10.9.1（compile）
- `spring-boot-dependencies-4.1.2.pom`：spring-framework 7.0.10、spring-security 7.1.2、spring-data-bom 2026.0.2、flyway 12.4.0、jooq 3.21.9、hibernate-validator 9.1.5.Final、jackson-bom 3.1.7、lettuce 7.5.2.RELEASE、micrometer 1.17.2、micrometer-tracing 1.7.2、opentelemetry 1.62.0、spring-grpc 1.1.2、grpc-java 1.84.1、protobuf-maven-plugin 5.1.11、protobuf-java 4.36.2、testcontainers 2.0.5、junit-jupiter 6.0.3、mockito 5.23.0、assertj 3.27.7、tomcat 11.0.27、logback 1.5.38；未管理 nimbus-jose-jwt
- endoflife.date：eclipse-temurin 25 LTS 25.0.5+8（支持到 2031-09-30）、27 非 LTS；spring-boot 4.1.2（支持到 2027-07-31）；postgresql 18.7（2026-11-09）；redis 8.10.3
- EdDSA 与 Nimbus claims 校验结论来源：独立审查对 spring-security-oauth2-jose 7.1.2 `SignatureAlgorithm` / `NimbusJwtDecoder` / `JwtTimestampValidator`、Nimbus 10.9.1 / 10.10 `DefaultJWTProcessor` / `DefaultJWSVerifierFactory` / `OctetKeyPair` / `KeyConverter` 的源码核对；spring-security issue #17098
- 未重新查询、沿用 v1 核对值：Maven Wrapper 3.3.4、Docker 镜像 `eclipse-temurin:25.0.5_8-jre-noble`、prek、Trivy、gitleaks、hadolint、actionlint、zizmor
