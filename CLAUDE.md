# springboot-template

> 本文件面向 AI 助手（`AGENTS.md` 是本文件的符号链接）。人类开发者请看 [README.md](README.md)。

Spring Boot 后端模板。对外行为以《跨语言平台约定》[`docs/platform-conventions.md`](docs/platform-conventions.md)（下称「约定」）为准；改造方案与批次划分见 `TEMPLATE_PLAN.md`（v2），本文件与约定、方案冲突时以约定、方案为准。
Java 25、Spring Boot 4.1.2、Maven 多模块（`template-platform`、`template-app`、`coverage-report`；`tests/e2e` 在 `-Pe2e`），包名 `tech.xingyunqi.template`。使用文档在 `docs/`。

## 命令：一律通过 Makefile

|                       任务                       |                    命令                     |
|------------------------------------------------|-------------------------------------------|
| 安装 Git 钩子（prek）                                | `make install`                            |
| 启动本地 Postgres、Redis、Mailpit                    | `make infra`                              |
| 迁移 / 种子数据 / 本地启动                               | `make migrate` / `make seed` / `make dev` |
| 格式化                                            | `make fmt`                                |
| lint（spotless:check、enforcer、Checkstyle、typos） | `make lint`                               |
| 类型门禁（Error Prone + NullAway）                   | `make type-check`                         |
| 单元测试 + ArchUnit                                | `make test`                               |
| 单元 + 集成测试（Testcontainers，需要 Docker）            | `make it`                                 |
| 导出 OpenAPI 并覆盖 `openapi/openapi.json` / 比对     | `make openapi` / `make openapi-check`     |
| CI 门禁（覆盖率行 ≥80%、分支 ≥70%，测试数量下限）                | `make test-ci`                            |
| E2E（构建镜像，compose 起完整服务栈后黑盒测试）                  | `make e2e`                                |
| 迁移校验                                           | `make migrations`                         |
| 生成模块骨架（按 `todos` 的形态）                          | `make module NAME=demo`                   |
| 本地 CI                                          | `make ci`                                 |

`make check` = spotless:check + 编译 + Checkstyle + 单元测试 + ArchUnit，是 pre-push 钩子。宣称改动完成之前，`make check`、`make it`、`make openapi-check` 必须通过；涉及部署形态的改动再跑 `make e2e` 与 `make docker-build`。`make module NAME=demo` 生成包 `demos`（实体 `Demo`、表 `demos`、权限码 `demo:read` / `demo:write`、common 迁移与集成测试），生成后执行 `make openapi`；生成器模板由 `todos` 导出，`ModuleGeneratorTest` 校验两者一致，改 `todos` 时同步改模板。

`cp .env.example .env` 后可直接 `make infra`、`make migrate`、`make seed`、`make dev`；`.env.example` 的 `AUTH_SIGNING_KEY` 只用于本地开发，生产要求见 `docs/deploy.md`。测试 JVM 排除应用环境变量（根 `pom.xml` 的 `test.excluded-environment-variables`），`.env` 不影响测试。

## OpenAPI：code-first

- springdoc 从 controller 与 DTO 生成 `/openapi.json`（`DOCS_ENABLED` 控制，未设置时生产关闭），`/docs` 为 Scalar 页面。
- `openapi/openapi.json` 是导出结果（键排序、2 空格缩进），由 `OpenApiExportIT` 比对；改动接口、DTO 或校验注解后执行 `make openapi` 并一起提交。
- `docs/platform-conventions.md` 与 fastapi-temp、go-template 逐字节相同，不在本仓库单独修改；需要改动时写进汇报，由协调方统一修改并同步。
- 成功信封 `{code: 0, message: "ok", data}`，错误信封与错误码见约定 §2；`@RawResponse` 的 handler 不包信封。

## 分层

|         位置          |                                                                                                          内容                                                                                                          |
|---------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `template-platform` | 与业务无关的自动配置：`web`（信封、异常、分页、游标、排序）、`error`、`json`、`security`（过滤器链、EdDSA、`PublicEndpoints`、`CurrentUser`、权限码）、`ratelimit`、`redis`、`idempotency`、`identity`（`UserDataCleaner`）、`observability`、`storage`、`mail`、`config` |
| `template-app`      | 按功能分包：`auth`、`users`、`sessions`、`rbac`、`verification`、`files`、`audit`、`jobs`、`mail`、`kv`、`jdbc`、`integrations`、`todos`（CRUD 示例）、`cli`（`AppRole`：api / worker / migrate / seed，`Seeder`）                              |

- 每个功能包内：`web/`（controller、请求 / 响应 DTO）→ 包根（service、领域 record、事件）→ `persistence/`（Spring Data JDBC 实体与仓库、`JdbcClient` 查询）。
- 每个功能包在 `persistence/` 下声明自己的 `@EnableJdbcRepositories`（`*Repositories`），身份模块（auth、users、sessions、rbac）的 bean 与仓库只在签发角色装配。
- `web` 不访问 `persistence`；service 不依赖 `web`、Servlet、分页 / 游标等 web 类型；功能包之间无环；`files`、`audit`、`todos` 不依赖身份模块；实体用 `@Table` 写明复数表名（ArchUnit）。
- 每个 handler 有 `@Operation(operationId)`（全局唯一）；公开接口标 `@PermitAll`，可选登录再加 `@OptionalAuthentication`，其余标 `@PreAuthorize`（权限码与 `PermissionRegistry` 一致）；需要近期登录加 `@RequireRecentLogin`。
- 请求 DTO 用 Bean Validation 注解；校验错误按约定 §2.3 映射。
- 配置只通过 `@ConfigurationProperties` record 读取，`application.yml` 只写 `${ENV:default}`，不分 profile 文件。
- 迁移在 `db/migration/common`（所有角色）与 `db/migration/identity`（签发角色）。

## 架构决策

- 认证：Spring Security 过滤器链 + `oauth2ResourceServer`，EdDSA（Ed25519）签发与校验，access 令牌带吊销检查；方法级授权用 `@PermitAll` / `@PreAuthorize`；设置 `AUTH_SIGNING_KEY` 为签发角色，`AUTH_JWKS_URL` 为验证角色。
- 持久层：Spring Data JDBC + `JdbcClient`；唯一性检查在事务级 advisory lock 下执行。
- 事务：service 写方法 `@Transactional`；密码哈希、外部 HTTP 调用不在事务内（`TransactionOperations` 拆分）；提交后副作用用 `@Async @TransactionalEventListener(AFTER_COMMIT)` 投递。
- 虚拟线程：连接池即数据库并发上限，同一线程持有连接时不再申请第二个（不用 `REQUIRES_NEW`；返回带 `@MappedCollection` 聚合的仓库方法标 `@Transactional`，ArchUnit 检查）。
- 队列与定时任务用 JobRunr（表前缀 `<DATABASE_SCHEMA>.`）；任务在 worker 执行，非生产 api 默认进程内执行（`JOBS_IN_PROCESS`）；任务参数只放 id 与少量值，敏感值加密后入参。
- 迁移由一次性 `APP_ROLE=migrate` 执行（含 JobRunr 建表），api / worker 不跑 Flyway。
- 镜像不写 Dockerfile `HEALTHCHECK`（worker / migrate 共用镜像且无端口），健康检查只配在 compose 的 api 服务（`java -cp /app/probe HealthProbe <url>`，探测 `/health/ready`）。

## 禁止事项

- 手改 `docs/platform-conventions.md`、`openapi/openapi.json`（只由 `make openapi` 生成）。
- 新增约定之外的对外接口；OpenAPI 变更不同时提交 `openapi/openapi.json`。
- 使用 `jakarta.transaction.Transactional`；在 service 内捕获数据访问异常后吞掉或改写为业务错误。
- 字段注入、`@Value` 注入、`System.getenv`、`System.out` / `System.err`。
- 引入 Hutool、Sa-Token、MyBatis / MyBatis-Plus、`org.dromara` 依赖（enforcer 与 ArchUnit 双重禁止）。
- 测试中跳过 Testcontainers（不用 `disabledWithoutDocker`）；用外层事务包裹依赖提交语义的测试。
- 为让 CI 通过而降低 JaCoCo 阈值或 `ci/test-floor.properties` 下限；随被测代码一起删除的测试除外，此时按删除后的实际数量重设下限，并在汇报与提交说明中列出删除的测试类。

## 注释规范

- 禁止段落式注释：不复述代码在做什么，不写"为什么不用另一种写法"的论证，不在 JSDoc 里写背景故事。
- 注释只描述**当前**代码，不写变更历史：禁止"原来/之前/现在改/不再/已修复/回归/新增了/移除了"等字眼；变更原因交给 commit message。
- 测试用例名只陈述行为，不写"回归 / 防止 / 修复"。
- 通过 Agent 派发的子任务同样受本规则约束，派发时必须把本规则原文写进提示词，并要求其收尾时统计新增注释行数。

Java 中的对应：

- 「JSDoc」对应 Javadoc。
- 「测试用例名」对应测试方法名与 `@DisplayName`。

Checkstyle（`config/checkstyle/checkstyle.xml`）检查注释中的变更历史字眼与测试名中的「回归 / 防止 / 修复」；prek pre-commit 钩子对 Java 注释做同样的检查。

## 提交与推送

- **只有用户当次明确说「提交 / commit」才能提交**。"开始做吧""继续""按这个改""可以"都只是让你写代码，不是让你提交。
- 一次提交授权只覆盖那一批改动，**不延续到后续任务**。下一轮要提交必须重新拿到许可。
- 改完停在工作区，汇报改了什么 + 验证结果，等用户 review。想提交就问一句，别自己决定。
- push 同理，且比 commit 更严：没听到"推 / push"就不要推。
- 通过 Agent 派发的子任务同样受本规则约束，派发时必须把本规则原文写进提示词。

提交信息为 conventional commits（类型 feat、fix、docs、style、refactor、perf、test、build、ci、chore、revert，标题 ≤72 字符），由 commit-msg 钩子检查。
