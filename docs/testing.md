# 测试

## 分层

|     层      |                                            位置                                            |                         内容                         |          命令          |
|------------|------------------------------------------------------------------------------------------|----------------------------------------------------|----------------------|
| 单元         | `template-platform/src/test`、`template-app/src/test`（`*Test`）、`tools/generator/src/test` | 纯 Java 与切片测试；`ArchitectureTest`（分层、注解、禁用依赖）        | `make test`          |
| 集成         | `*IT`（failsafe）                                                                          | Testcontainers 下的完整应用：接口、角色、任务、存储                  | `make it`            |
| OpenAPI 导出 | `OpenApiExportIT`                                                                        | 导出的 `/openapi.json` 与 `openapi/openapi.json` 逐字节相同 | `make openapi-check` |
| 迁移         | `scripts/migrations.sh`                                                                  | 两种 schema × 两种角色的迁移、校验、清理与重建                       | `make migrations`    |
| E2E        | `tests/e2e`（`-Pe2e`）                                                                     | 生产镜像 + compose 完整服务栈的黑盒测试                          | `make e2e`           |

`make check`（pre-push）= spotless:check + 编译（Error Prone + NullAway）+ Checkstyle + 单元测试 + ArchUnit。宣称改动完成前 `make check`、`make it`、`make openapi-check` 须通过；涉及部署形态的改动另跑 `make e2e` 与 `make docker-build`。

## 集成测试基础设施

- `TestInfrastructure`：所有上下文共用的 Postgres 与 Redis 容器；模板库执行全部迁移，每个 Spring 上下文使用从它克隆的独立数据库
- `@AppTest`：签发角色的完整应用上下文与 MockMvc；`support/Api`、`support/Accounts` 封装请求与注册登录
- `TestEnvironment`：为每个上下文设置 `DATABASE_URL`、`REDIS_URL` 与运行时生成的签名密钥；`test.database=empty`（空库）、`test.signing-key=false`（验证角色）、`test.infrastructure=false`（自行提供连接）用于角色测试
- 其他容器：MinIO（`S3FileStorageIT`）、GreenMail（`MailIT`、`MailerIT`，进程内 SMTP）；外部 HTTP 用 `StubServer`；Mailpit 只用于 E2E
- 测试 JVM 排除应用环境变量（根 `pom.xml` 的 `test.excluded-environment-variables`），`.env` 不影响测试
- 不跳过 Testcontainers（不用 `disabledWithoutDocker`）；依赖提交语义的测试不用外层事务包裹

## 约定一致性

对外行为以约定为准，按约定章节由集成测试覆盖：

|       约定        |                                         测试                                          |
|-----------------|-------------------------------------------------------------------------------------|
| §1 运维端点         | `ApplicationSmokeIT`、`ProbesIT`（E2E）                                                |
| §2 信封、错误、校验     | `WebBehaviourTest`、各模块 IT 的校验用例                                                     |
| §3 分页 / 游标 / 排序 | `UsersIT`、`TodoIT`                                                                  |
| §4 数据类型         | `PlatformJsonTest`                                                                  |
| §5 令牌、会话、权限     | `AuthIT`、`EdDsaJwtDecoderTest`、`SecurityUnitTest`、`RefreshTokensTest`、`LastAdminIT` |
| §6 幂等、CORS      | `TodoIT`、`WebBehaviourTest`                                                         |
| §7、§11.6 限流     | `RateLimitsTest`、`GcraTest`、`AuthIT`                                                |
| §10 签发 / 验证角色   | `VerifierRoleIT`、`MigrateRoleIT`、`AppRoleIT`                                        |
| §11 身份接口        | `AuthIT`、`ProviderAuthIT`、`UsersIT`、`FilesHttpIT`、`UserJourneyIT`（E2E）              |

另两类检查：

- 导出比对：`openapi/openapi.json` 是 `/openapi.json` 的导出（键排序、2 空格缩进），由 `make openapi` 生成；`OpenApiExportIT` 比对两者，改接口、DTO 或校验注解后不重新导出会失败
- 生成器一致性：`ModuleGeneratorTest` 以 `NAME=todo` 生成模块后与仓库中的 `todos` 逐字节比对

## CI 门槛

`make test-ci`（`-Pci verify`）：

- JaCoCo 聚合（`coverage-report`）：行 ≥ 80%、分支 ≥ 70%
- `ci/test-floor.properties`：surefire 与 failsafe 实际执行的用例数不得低于下限；只在随被测代码一起删除测试时下调，并在提交说明中列出删除的测试类

`.github/workflows/check.yml` 的 job 与对应命令：

|      job      |             命令              |
|---------------|-----------------------------|
| Lint          | `make lint`、`make hadolint` |
| Workflow Lint | `make workflow-lint`        |
| Type Check    | `make type-check`           |
| Test          | `make test-ci`              |
| Migrations    | `make migrations`           |
| OpenAPI       | `make openapi-check`        |
| Security      | `make vuln`、gitleaks        |
| Build         | `make build`（含 SBOM 与迁移冒烟）  |
| Image Scan    | `make image-scan`           |
| E2E           | `make e2e`                  |

`make ci` 在本地依次运行全部 job。
