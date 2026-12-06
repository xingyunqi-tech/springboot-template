# 进程角色与工具

## APP_ROLE

`template-app` 打包为单一可执行 jar，同一镜像按 `APP_ROLE` 运行不同角色。`cli/AppRole`（`EnvironmentPostProcessor`）在启动早期读取它并覆盖对应的 Spring 属性；未知值启动失败。

| `APP_ROLE` |          Web          |                JobRunr background server                 | 结束 |                                   说明                                    |
|------------|-----------------------|----------------------------------------------------------|----|-------------------------------------------------------------------------|
| `api`（默认）  | 是（`APP_PORT`，默认 3000） | `JOBS_IN_PROCESS` 为真时运行；未设置时非生产为真、生产为假，生产设为 `true` 时启动失败 | 常驻 | 连接池 `DATABASE_POOL_SIZE`                                                |
| `worker`   | 否                     | 运行（含定时任务）                                                | 常驻 | 连接池 `WORKER_DATABASE_POOL_SIZE`（默认 10）                                  |
| `migrate`  | 否                     | 否                                                        | 退出 | Flyway 迁移（签发角色含 `identity`）与 JobRunr 建表，见 [database.md](database.md#迁移) |
| `seed`     | 否                     | 否                                                        | 退出 | 写入种子账号，见 [database.md](database.md#seed)                                |

```bash
make dev                    # api（读取 .env）
make migrate                # APP_ROLE=migrate
make seed                   # APP_ROLE=seed
make dev APP_ROLE=worker    # 本地一般不需要：非生产 api 进程内已运行任务

APP_ROLE=migrate java -jar template-app/target/template-app-*.jar   # 打包后只读环境变量，不读 .env
```

配置有误时（如 `AUTH_SIGNING_KEY` 与 `AUTH_JWKS_URL` 同时设置或都未设置、生产缺少必填项）进程启动失败并输出原因。收到 SIGTERM 后优雅停机：api 等待在途请求至多 30 秒，worker 等待在途任务至多 20 秒。

## 后台任务

JobRunr 以 Postgres 存储（表前缀 `<DATABASE_SCHEMA>.`），与是否配置 Redis 无关。任务经 `jobs/Jobs` 投递，需要在事务提交后投递的由调用方的 `@TransactionalEventListener(AFTER_COMMIT)` 触发；参数只放 id 与少量值，敏感值加密后入参；默认重试 3 次，background server 每 5 秒轮询、4 个 worker 线程，看板关闭。

|       任务       |          投递方          |                                  内容                                  |
|----------------|-----------------------|----------------------------------------------------------------------|
| `mail …`       | `MailDispatcher`      | 渲染中英模板（注册验证、重置密码等）并经 SMTP 发送                                         |
| `purge user …` | `UserPurgeDispatcher` | 注销后的数据清理：各 `UserDataCleaner` → 置空个人信息 → 发布 `user.deleted`；同一用户只建一个任务 |

定时任务由各模块声明 `RecurringTask` bean，运行 background server 的进程启动时登记，JobRunr 保证集群内单实例执行（cron 为 UTC）：

|            id             |    时间     |                  内容                  |
|---------------------------|-----------|--------------------------------------|
| `sessions-cleanup`        | 每小时第 17 分 | 删除过期会话及其 refresh                     |
| `one-time-tokens-cleanup` | 每小时第 23 分 | 删除过期的一次性令牌                           |
| `users-purge-pending`     | 每 15 分钟   | 为注销超过 1 小时仍未清理完成的用户重新投递 `purge user` |

## 模块生成器

`tools/generator` 以 `todos` 为模板生成一个完整模块：

```bash
make module NAME=demo
make openapi
```

`NAME` 为小写单数（字母开头，2–31 个小写字母或数字），派生名称：

|   项   |       `NAME=demo`        |         `NAME=category`          |
|-------|--------------------------|----------------------------------|
| 包 / 表 | `demos`                  | `categories`                     |
| 实体    | `Demo`                   | `Category`                       |
| 权限码   | `demo:read`、`demo:write` | `category:read`、`category:write` |
| 路由    | `/api/v1/demos`          | `/api/v1/categories`             |

生成内容：`template-app/.../<包>/` 下的领域类、service、权限声明、`UserDataCleaner`、`persistence/`（实体、仓库、`*Repositories`）、`web/`（controller、DTO），`db/migration/common/V<最大版本+1>__<表>.sql`，以及 `src/test/.../<包>/<实体>IT.java`。生成后只对这些文件执行 `spotless:apply`。

以下情况报错且不写任何文件：

- 名称是 Java 关键字，或与模板中用到的标识符相同（如 `order`、`tag`、`page`）
- 目标包已存在，或类名、表名、路由、权限码、operationId、审计 action 与仓库现有代码重复（如 `role`）

模板（`tools/generator/src/main/resources/templates/module/`，FreeMarker 方括号标签语法）由 `todos` 源码导出，`ModuleGeneratorTest` 以 `NAME=todo` 生成后与仓库中的 `todos` 逐字节比对；修改 `todos` 时同步修改模板。

## 脚本

|              脚本               |                                    用途                                     |
|-------------------------------|---------------------------------------------------------------------------|
| `scripts/migrations.sh`       | `make migrations` / `make build` 的迁移校验与冒烟，见 [database.md](database.md#迁移) |
| `scripts/bench/run.sh`        | 压测，见 [benchmark.md](benchmark.md)                                         |
| `scripts/spotless-apply.sh`   | pre-commit：对暂存文件执行 `spotless:apply`                                       |
| `scripts/check-commit-msg.sh` | commit-msg：conventional commits，标题 ≤72 字符                                 |
| `deploy/manage.sh`            | 部署目录中的发布与回滚，见 [deploy.md](deploy.md)                                      |

