# 数据库

PostgreSQL 18（需要 `uuidv7()`）。数据类型与时间格式见约定 §4，schema 独占与跨服务外键见约定 §10。

## 连接与 schema

|             变量              |                                    说明                                     |
|-----------------------------|---------------------------------------------------------------------------|
| `DATABASE_URL`              | `postgres://user:pass@host:5432/db?sslmode=...`，映射为 `spring.datasource.*` |
| `DATABASE_SCHEMA`           | 默认 `public`；连接的 `currentSchema`、Flyway 的 schema（不存在时创建）与 JobRunr 表前缀都取此值  |
| `DATABASE_POOL_SIZE`        | api 连接池上限，默认 20                                                           |
| `WORKER_DATABASE_POOL_SIZE` | worker 连接池上限，默认 10                                                        |

连接初始化执行 `SET TIME ZONE 'UTC'`。多个服务共用一个库时各用一个 schema。

## 表

| 迁移 location |         表         |                                        说明                                        |
|-------------|-------------------|----------------------------------------------------------------------------------|
| `common`    | `files`           | 上传文件元数据，`storage_key` 指向存储中的对象                                                   |
| `common`    | `audit_logs`      | 审计日志（`actor_id`、`action`、`resource_type`、`resource_id`、`request_id`、`ip`）        |
| `common`    | `todos`           | 示例模块：`owner_id`、`title`、`description`、`status`（open / done）、`due_date`、`version` |
| JobRunr     | `jobrunr_*`       | JobRunr 存储，由 migrate 角色建表                                                        |
| `identity`  | `users`           | 邮箱与手机号在未删除用户中唯一；软删 `deleted_at`，清理后 `purged_at`                                  |
| `identity`  | `user_roles`      | 用户的角色（`admin` / `user`）                                                          |
| `identity`  | `user_identities` | 第三方身份（`provider`、`subject`、`union_id`）                                           |
| `identity`  | `sessions`        | 会话：设备信息、`expires_at`、`revoked_at`                                                |
| `identity`  | `refresh_tokens`  | refresh 的 SHA-256、宽限期加密令牌对                                                       |
| `identity`  | `one_time_tokens` | 邮箱验证与重置密码令牌的 SHA-256                                                             |

- 主键 `uuid DEFAULT uuidv7()`，时间列 `timestamptz`，应用写入时截断到微秒
- 非身份表的 `owner_id` / `actor_id` 不建指向 `users` 的外键：验证角色没有 `users` 表，用户数据由 `UserDataCleaner` 清理
- 实体用 Spring Data JDBC（`@Table` 写明复数表名），复杂查询用 `JdbcClient`；唯一性检查在事务级 advisory lock 下执行
- 返回带 `@MappedCollection` 聚合（如 `UserEntity` 的 `roles`）的仓库方法标 `@Transactional`（ArchUnit），子集合在同一连接上加载

## 迁移

- 位置：`template-app/src/main/resources/db/migration/common`（所有角色）与 `.../identity`（签发角色，设置了 `AUTH_SIGNING_KEY` 时加入）
- 版本号在两个目录间统一递增（当前 V1 common、V2 identity、V3 todos），`spring.flyway.out-of-order=true`
- 只由一次性的 `APP_ROLE=migrate` 执行（含 JobRunr 建表）；api 与 worker 不跑 Flyway
- 已发布的迁移不修改，变更写新版本
- `make module NAME=demo` 在 `common` 下生成版本号顺延的建表迁移

`make migrations`（`scripts/migrations.sh`）在临时 Postgres 上对 `DATABASE_SCHEMA` ∈ {`public`, `tenant`} × 角色 ∈ {签发, 验证} 执行：migrate → `flyway validate` → 导出结构 → `flyway clean` → 再次 migrate，比较两次结构。`make build` 另对空库执行一次签发角色的 migrate 冒烟。

## Seed

`APP_ROLE=seed`（`make seed`），只在签发角色执行，已存在的账号不修改：

| 环境  |                                            行为                                            |
|-----|------------------------------------------------------------------------------------------|
| 非生产 | 创建 `admin@example.com`（`admin` 与 `user`）与 `user@example.com`（`user`），密码 `Secret00`，邮箱已验证 |
| 生产  | 设置了 `SEED_ADMIN_EMAIL` 与 `SEED_ADMIN_PASSWORD` 且没有可用 `admin` 时创建该管理员；未设置时跳过              |

## 本地

`make infra` 启动 Postgres（:5432）、Redis（:6379）与 Mailpit；`.env.example` 的 `DATABASE_URL` 指向它。集成测试用 Testcontainers 起独立容器，不读 `.env`。
