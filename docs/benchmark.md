# 压测（k6）

登录、本人资料、用户列表、todos 列表四个接口在固定资源限制下的吞吐与延迟。测试日期 2026-12-06。

## 环境

|    项     |                                                                                    值                                                                                     |
|----------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| 机器       | Apple M1 Max，10 核，32 GB                                                                                                                                                  |
| Docker   | Docker Desktop，Engine 28.5.1，Compose 2.40.2，VM 分配 10 CPU、7.75 GiB 内存                                                                                                     |
| 压测工具     | `grafana/k6:2.3.0`，容器接入被测栈的 compose 网络，直连 `http://api:3000`                                                                                                              |
| api 容器限制 | `cpus: 2`、`mem_limit: 1g`；Postgres、Redis、worker、Mailpit 不限                                                                                                               |
| 镜像       | `springboot-template:bench`（`Dockerfile` 的 `production` 目标）：Temurin JRE 25.0.5，`-XX:+UseZGC -XX:MaxRAMPercentage=60`                                                     |
| 依赖       | PostgreSQL 18.6、Redis 8.10.3                                                                                                                                             |
| 配置       | `docker/docker-compose.{base,postgres,redis,ci}.yaml`：`APP_ENV=production`、JSON 访问日志、`TRUSTED_PROXIES=1`；连接池 `DATABASE_POOL_SIZE` 默认 20；`PASSWORD_HASH_CONCURRENCY` 默认 2 |
| 限流       | override 设 `RATE_LIMIT_ENABLED=false`（只关闭私有与默认规则）；约定 §7、§11.6 的共享规则仍生效，登录请求带随机 `X-Forwarded-For` 以分散按 IP 的计数                                                             |

## 方法

```bash
make docker-build IMAGE=springboot-template:bench
scripts/bench/run.sh up       # 起栈：migrate → seed → api + worker
scripts/bench/run.sh bench    # 依次运行并输出报告（OUT_DIR 指定结果目录）
scripts/bench/run.sh down
```

|   接口    |                       请求                       |               账号                |
|---------|------------------------------------------------|---------------------------------|
| `login` | `POST /api/v1/auth/email/login`                | `user@example.com` / `Secret00` |
| `me`    | `GET /api/v1/me`                               | `user@example.com` 的 access 令牌  |
| `users` | `GET /api/v1/users?pageSize=10`                | `admin@example.com` 的 access 令牌 |
| `todos` | `GET /api/v1/todos?pageSize=10`（setup 先建 20 条） | `user@example.com` 的 access 令牌  |

- 每个接口单独运行 k6：`constant-vus`，40 s，前 10 s 预热，只统计之后 30 s 内发出的请求；VU 无思考时间；VU 分 10、50 两档
- RPS = 统计窗口内完成的请求数 / 30 s；p50 / p95 / p99 为 `http_req_duration`；错误率为 `http_req_failed`
- 资源：k6 运行期间循环取 `docker stats` 的 api 容器 CPU 与内存，每秒取一次 `/metrics` 的堆用量与 `/health/live` 状态码
- refresh 不在压测中：约定 §11.6 限制每个会话每分钟 30 次，吞吐由限流决定

## 结果

压测期间宿主机同时运行其他项目，5 分钟 load average 约 16–24，绝对吞吐受其影响，档位之间可比，与其他日期的结果不直接可比。

|  接口   | VU |  请求数  |  RPS   | p50 (ms) | p95 (ms) | p99 (ms) | 错误率 |
|-------|----|-------|--------|----------|----------|----------|-----|
| login | 10 | 917   | 30.6   | 308.6    | 524.4    | 687.1    | 0%  |
| login | 50 | 899   | 30.0   | 1598.3   | 2842.1   | 4683.9   | 0%  |
| me    | 10 | 29096 | 969.9  | 6.9      | 33.2     | 62.8     | 0%  |
| me    | 50 | 24027 | 800.9  | 49.8     | 132.5    | 218.4    | 0%  |
| users | 10 | 26703 | 890.1  | 8.6      | 25.3     | 50.6     | 0%  |
| users | 50 | 32996 | 1099.9 | 37.1     | 98.7     | 143.8    | 0%  |
| todos | 10 | 35790 | 1193.0 | 5.6      | 24.3     | 52.3     | 0%  |
| todos | 50 | 40897 | 1363.2 | 29.1     | 77.6     | 104.9    | 0%  |

|  接口   | VU | CPU 峰值 | 内存峰值 (MiB) | 堆峰值 (MiB) | live 非 200 / 探测次数 |
|-------|----|--------|------------|-----------|-------------------|
| login | 10 | 215%   | 884        | 452       | 0 / 36            |
| login | 50 | 205%   | 918        | 402       | 0 / 22            |
| me    | 10 | 208%   | 897        | 534       | 0 / 38            |
| me    | 50 | 222%   | 917        | 482       | 0 / 36            |
| users | 10 | 205%   | 904        | 466       | 0 / 40            |
| users | 50 | 214%   | 918        | 498       | 0 / 37            |
| todos | 10 | 220%   | 910        | 492       | 0 / 38            |
| todos | 50 | 208%   | 915        | 450       | 0 / 38            |

## 分析

- 读接口在 10 VU 时 api 的 2 CPU 已用满；50 VU 时吞吐不随 VU 增长（受宿主机负载影响，档位间波动在 ±25% 内），延迟随排队上升，没有错误
- `login` 受 argon2id（19 MiB、t=2）与 `PASSWORD_HASH_CONCURRENCY=2` 限制，吞吐与 VU 无关，50 VU 时延迟为排队等待哈希许可的时间
- 返回 `UserEntity` 的仓库方法在只读事务内执行，`roles` 在同一连接上加载；并发请求数超过连接池大小（20）时只排队等待连接，不会互相占用。`UserReadConcurrencyIT` 以 2 个连接、24 个并发请求覆盖该场景
- 只读事务的开销：同一栈上交替运行无事务与有事务的两个构建（`me`、`users`，10 VU，各两轮），差异在波动范围内：

|  接口   | 轮次 | 无事务 RPS | 有事务 RPS |
|-------|----|---------|---------|
| me    | 1  | 1055.2  | 1157.9  |
| me    | 2  | 1158.9  | 1126.3  |
| users | 1  | 1296.0  | 1465.0  |
| users | 2  | 1399.6  | 1308.4  |

- 存活探针在全部档位都返回 200；容器内存峰值约 920 MiB（1 GiB 限制，堆上限约 614 MiB）

## JDK 25 AOT cache 评估

AOT cache 只覆盖从 classpath 上 jar 加载的类，镜像的 `JarLauncher` 分层目录不适用，评估用 `java -Djarmode=tools -jar app.jar extract` 的布局（`app.jar` + `lib/`）：先以 `-XX:AOTCacheOutput=app.aot -Dspring.context.exit=onRefresh` 做一次训练运行生成缓存（约 100 MB），再以 `-XX:AOTCache=app.aot` 启动。三种方式各启动 6 次（`cpus: 2`、`mem_limit: 1g`，与 api 相同的环境变量与依赖），取中位数：

|           启动方式           | Spring 报告的启动时间 (s) | 进程运行时间 (s) | 到 `/health/ready` 返回 200 (ms) | 就绪后内存 (MiB) |
|--------------------------|--------------------|------------|-------------------------------|-------------|
| 镜像现状（`JarLauncher` 分层目录） | 5.46               | 5.77       | 6578（6458–6904）               | 701         |
| `extract` 布局，`java -jar` | 5.27               | 5.52       | 6337（6137–6650）               | 677         |
| `extract` 布局 + AOT cache | 4.09               | 4.28       | 5060（4939–5232）               | 734         |

结论：不写入 Dockerfile。启动快约 1.5 s（23%），但 api 与 worker 都是常驻进程，启动时间不在请求路径上；代价是训练运行要在镜像构建时连接 Postgres 与 Redis（或为训练单独裁剪配置）、镜像增加约 100 MB、内存增加约 35–55 MiB，且缓存与 JDK 版本和 classpath 绑定，每次构建都要重新生成。需要缩短扩缩容冷启动时再评估。
