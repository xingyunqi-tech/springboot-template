# 压测（k6）

登录、本人资料、用户列表、todos 列表四个接口在固定资源限制下的吞吐与延迟。测试日期 2026-12-05。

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

|  接口   | VU |  请求数  |  RPS   | p50 (ms) | p95 (ms) | p99 (ms) | 错误率 |
|-------|----|-------|--------|----------|----------|----------|-----|
| login | 10 | 1627  | 54.2   | 168.8    | 307.0    | 407.6    | 0%  |
| login | 50 | 1     | 0      | 997.2    | 997.2    | 997.2    | 0%  |
| me    | 10 | 52665 | 1755.5 | 4.5      | 13.5     | 25.3     | 0%  |
| me    | 50 | 50    | 1.7    | 30268.1  | 30396.9  | 30398.2  | 78% |
| users | 10 | 45548 | 1518.3 | 5.4      | 13.6     | 25.7     | 0%  |
| users | 50 | 51417 | 1713.9 | 33.8     | 75.5     | 101.3    | 0%  |
| todos | 10 | 44151 | 1471.7 | 5.3      | 15.5     | 30.3     | 0%  |
| todos | 50 | 42984 | 1432.8 | 30.1     | 69.7     | 89.8     | 0%  |

|  接口   | VU | CPU 峰值 | 内存峰值 (MiB) | 堆峰值 (MiB) | live 非 200 / 探测次数 |
|-------|----|--------|------------|-----------|-------------------|
| login | 10 | 204%   | 928        | 440       | 0 / 35            |
| login | 50 | 177%   | 970        | 392       | 0 / 43            |
| me    | 10 | 204%   | 947        | 526       | 0 / 39            |
| me    | 50 | 29%    | 971        | 540       | 0 / 57            |
| users | 10 | 207%   | 960        | 520       | 0 / 39            |
| users | 50 | 205%   | 970        | 494       | 0 / 51            |
| todos | 10 | 208%   | 930        | 516       | 0 / 39            |
| todos | 50 | 204%   | 968        | 500       | 0 / 39            |

## 分析

- 10 VU 下读接口（`me`、`users`、`todos`）约 1500–1750 RPS，p99 约 30 ms，api 的 2 CPU 已用满；50 VU 时 `users`、`todos` 吞吐持平、延迟随排队线性上升，没有错误
- `login` 受 argon2id（19 MiB、t=2）与 `PASSWORD_HASH_CONCURRENCY=2` 限制，10 VU 下约 54 RPS
- `login` 与 `me` 在 50 VU 下停滞：连接池 20 个连接全部处于占用状态，等待者 50 余个，请求在 30 s 连接超时后失败。`run.sh` 按 VU 档位外层、接口内层执行，`me` 50 VU 紧接 `login` 50 VU 运行，仍受其积压影响。线程转储显示占用连接的线程正在读取 `users` 结果集，并为加载 `user_roles` 集合申请第二个连接：`UserService` 的 `findByEmailAndDeletedAtIsNull`、`findByIdAndDeletedAtIsNull` 等聚合读取不在事务内执行。同类的事务外聚合读取在并发超过 `DATABASE_POOL_SIZE` 时都有互相等待的风险，本次在 `login`、`me` 上触发，`users` 50 VU 未触发
- 存活探针在全部档位都返回 200；容器内存峰值约 970 MiB（1 GiB 限制，堆上限约 614 MiB）

