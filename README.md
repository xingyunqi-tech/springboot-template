# springboot-template

Spring Boot 后端模板。对外行为遵守《跨语言平台约定》[docs/platform-conventions.md](docs/platform-conventions.md)（与 fastapi-temp、go-template 同一份文件），服务导出自己的 OpenAPI 文档供任意前端生成客户端。改造方案见 [TEMPLATE_PLAN.md](TEMPLATE_PLAN.md)，开发约定见 [CLAUDE.md](CLAUDE.md)。

|     项     |                                            选型                                             |
|-----------|-------------------------------------------------------------------------------------------|
| 语言 / 构建   | Java 25（Temurin）、Maven Wrapper（多模块，`${revision}` + flatten）                               |
| Web       | Spring Boot 4.1.2、Spring MVC + Tomcat、虚拟线程；code-first OpenAPI（springdoc），`/docs` 为 Scalar |
| JSON      | Jackson 3                                                                                 |
| 数据        | PostgreSQL 18、Spring Data JDBC + `JdbcClient`、Flyway、HikariCP                             |
| 认证        | Spring Security 7 资源服务器，EdDSA（Ed25519）access 令牌 + 轮换 refresh + 会话吊销；方法级授权                 |
| 缓存 / 限流   | Redis 8（Lettuce）；GCRA 限流、幂等记录、吊销键；未配置 `REDIS_URL` 时用进程内实现                                 |
| 队列 / 定时任务 | JobRunr（Postgres 存储，表前缀 `<DATABASE_SCHEMA>.`）                                             |
| 可观测性      | 结构化日志、Micrometer + Prometheus、OpenTelemetry、Sentry                                        |
| 质量        | Spotless、Error Prone + NullAway、Checkstyle、ArchUnit、JUnit + Testcontainers、JaCoCo、prek    |

## 对接方式

- 前端从 `GET /openapi.json`（或入库的 [openapi/openapi.json](openapi/openapi.json)）生成客户端；`DOCS_ENABLED` 控制文档路由，未设置时生产关闭
- 成功信封 `{code: 0, message: "ok", data}`，错误信封、错误码、校验错误形状、分页 / 游标 / 排序参数、令牌与会话语义见约定
- 同一份约定的其他实现（fastapi-temp、go-template）可互换：前端改 `baseURL` 即可切换
- 其他服务只校验令牌时以验证角色部署（设置 `AUTH_JWKS_URL`），见 [docs/architecture.md](docs/architecture.md#两种角色)

## 功能

- 统一信封、错误码与 i18n（`Accept-Language`，zh / en）、Request ID、CORS、安全头、请求体上限、限流、`Idempotency-Key`
- 认证：邮箱注册与验证、密码登录、找回密码、短信验证码登录、微信与支付宝登录、refresh 轮换、会话（设备）管理、近期登录要求，见 [docs/auth.md](docs/auth.md)
- 用户管理、RBAC（角色 `admin` / `user`、平台与服务私有权限码）、注销与异步数据清理（`user.deleted`）
- 文件上传（`local` / `s3`）、签名下载地址、头像
- 审计日志、邮件（中英模板，JobRunr 投递）、定时清理任务
- 健康检查 `/health/live`、`/health/ready`，指标 `/metrics`（`METRICS_TOKEN`）
- 示例模块 `todos`（CRUD、分页排序、游标、乐观锁、私有权限码）与按其形态生成模块的 `make module NAME=demo`

## 快速开始

前置：JDK 25、Docker；可选 [uv](https://docs.astral.sh/uv/)（`make lint` 的 typos 需要）与 [prek](https://github.com/j178/prek)。

```bash
make install          # 安装 Git 钩子（prek）
cp .env.example .env  # 开发配置；AUTH_SIGNING_KEY 只用于本地
make infra            # Postgres :5432、Redis :6379、Mailpit（SMTP :1025、网页 :8025）
make migrate          # Flyway 迁移 + JobRunr 建表后退出
make seed             # 非生产写入 admin@example.com / user@example.com，密码 Secret00
make dev              # http://localhost:3000，文档 http://localhost:3000/docs
```

非生产环境 api 进程内运行 JobRunr（`JOBS_IN_PROCESS` 未设置时非生产为真），邮件与清理任务无需单独起 worker；生产由 `APP_ROLE=worker` 执行。

## 目录结构

```text
template-platform/   与业务无关的自动配置：web、error、json、security、ratelimit、redis、idempotency、identity、observability、storage、mail、config
template-app/        按功能分包：auth、users、sessions、rbac、verification、files、audit、jobs、mail、kv、jdbc、integrations、todos、cli
  src/main/resources/db/migration/{common,identity}/   迁移（所有角色 / 签发角色）
tools/generator/     模块生成器（模板由 todos 导出）
tests/e2e/           黑盒 E2E（-Pe2e）
coverage-report/     JaCoCo 聚合
openapi/openapi.json 导出的 OpenAPI 文档（make openapi 生成）
docker/  deploy/  scripts/  config/  ci/  docs/
```

## 测试分层

|    层    |                            内容                            |          命令          |
|---------|----------------------------------------------------------|----------------------|
| 单元      | platform 与 app 的纯 Java 测试、ArchUnit 分层规则                  | `make test`          |
| 集成      | Testcontainers（Postgres、Redis、MinIO）与 GreenMail下的接口与角色测试 | `make it`            |
| OpenAPI | 导出 `/openapi.json` 与入库文件逐字节比对                            | `make openapi-check` |
| 迁移      | 两种 schema × 两种角色的迁移、校验、清理与重建                             | `make migrations`    |
| E2E     | 构建镜像，compose 起完整服务栈后黑盒测试                                 | `make e2e`           |

覆盖率门槛（行 ≥ 80%、分支 ≥ 70%）与测试数量下限由 `make test-ci` 检查，见 [docs/testing.md](docs/testing.md)。

## Make 目标

`make help` 列出全部目标。常用：

|            目标            |                                    说明                                     |
|--------------------------|---------------------------------------------------------------------------|
| `make fmt` / `make lint` | 格式化 / spotless:check、enforcer、Checkstyle、typos                            |
| `make check`             | 格式检查 + 编译（Error Prone / NullAway）+ Checkstyle + 单元测试 + ArchUnit（pre-push） |
| `make it`                | 单元 + 集成测试与聚合覆盖率                                                           |
| `make openapi`           | 导出 OpenAPI 并覆盖 `openapi/openapi.json`                                     |
| `make module NAME=demo`  | 生成模块（包 `demos`、表 `demos`、权限码 `demo:*`、迁移与集成测试）                            |
| `make e2e`               | 镜像 + compose + E2E                                                        |
| `make docker-build`      | 构建生产镜像                                                                    |
| `make ci`                | 本地运行 CI 的全部 job                                                           |

## 文档

|                           文档                            |            内容            |
|---------------------------------------------------------|--------------------------|
| [platform-conventions.md](docs/platform-conventions.md) | 跨语言平台约定（三仓库同步，不在本仓库单独修改） |
| [architecture.md](docs/architecture.md)                 | 模块、请求链路、两种角色、gRPC 接入     |
| [auth.md](docs/auth.md)                                 | 认证与授权的实现与配置              |
| [database.md](docs/database.md)                         | 表、schema、迁移、seed         |
| [testing.md](docs/testing.md)                           | 测试分层、约定一致性、导出比对、CI       |
| [cli.md](docs/cli.md)                                   | 进程角色、后台任务、模块生成器、脚本       |
| [deploy.md](docs/deploy.md)                             | 镜像、compose、环境变量、发布       |
| [benchmark.md](docs/benchmark.md)                       | 压测方法与结果                  |

