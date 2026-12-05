#!/usr/bin/env bash
# 在临时 Postgres 容器上校验迁移。check：DATABASE_SCHEMA 取 public 与 tenant、迁移目录取签发角色（common + identity）与验证角色（common），
# 每种组合在空库上 APP_ROLE=migrate → flyway validate → 结构导出 → flyway clean → 再次 migrate，两次结构相同。
# smoke：只对空库执行一次签发角色的 APP_ROLE=migrate（build 门禁）。
#
# 变量：MIGRATIONS_PG_IMAGE（默认与 docker/infra.compose.yaml 相同）、APP_JAR（默认 template-app/target 下的可执行 jar）
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MODE="${1:-check}"
IMAGE="${MIGRATIONS_PG_IMAGE:-$(sed -n 's/^ *image: *\(postgres:.*\)$/\1/p' "$ROOT/docker/infra.compose.yaml" | head -1)}"
JAR="${APP_JAR:-$(find "$ROOT/template-app/target" -maxdepth 1 -name 'template-app-*.jar' ! -name '*-plain.jar' | head -1)}"
MIGRATIONS="$ROOT/template-app/src/main/resources/db/migration"
CONTAINER="springboot-template-migrations-$$"
STAGE="$(mktemp -d)"

cleanup() {
  docker rm -f "$CONTAINER" >/dev/null 2>&1 || true
  rm -rf "$STAGE"
}
trap cleanup EXIT

[[ -n "$JAR" && -f "$JAR" ]] || { echo "缺少 template-app 可执行 jar，先执行 ./mvnw -DskipTests package" >&2; exit 1; }

openssl genpkey -algorithm ed25519 -out "$STAGE/signing.pem"
SIGNING_KEY="$(cat "$STAGE/signing.pem")"

docker run -d --name "$CONTAINER" -e POSTGRES_USER=root -e POSTGRES_PASSWORD=secret -e POSTGRES_DB=postgres \
  -p 127.0.0.1::5432 "$IMAGE" >/dev/null
for i in $(seq 1 60); do
  docker exec "$CONTAINER" pg_isready -q -h 127.0.0.1 -U root -d postgres && break
  [[ $i -eq 60 ]] && { docker logs "$CONTAINER" >&2; exit 1; }
  sleep 1
done
PORT="$(docker port "$CONTAINER" 5432/tcp | head -1 | sed 's/.*://')"

psql() {
  docker exec "$CONTAINER" psql -qAt -v ON_ERROR_STOP=1 -U root -d "$1" -c "$2"
}

# migrate <db> <schema> <role: issuer|verifier>
migrate() {
  echo "==> APP_ROLE=migrate（$1，DATABASE_SCHEMA=$2，$3）"
  local auth=(AUTH_SIGNING_KEY="$SIGNING_KEY")
  [[ "$3" == verifier ]] && auth=(AUTH_JWKS_URL=https://auth.invalid/.well-known/jwks.json)
  env -u AUTH_SIGNING_KEY -u AUTH_JWKS_URL -u AUTH_VERIFY_KEYS -u REDIS_URL -u SENTRY_DSN -u DATABASE_POOL_SIZE \
    -u OTEL_EXPORTER_OTLP_ENDPOINT -u OTEL_METRICS_EXPORTER -u JAVA_TOOL_OPTIONS \
    APP_ROLE=migrate APP_ENV=development OTEL_SERVICE_NAME=migrations OTEL_SDK_DISABLED=true \
    AUTH_ISSUER=https://auth.invalid AUTH_AUDIENCE=migrations "${auth[@]}" \
    DATABASE_URL="postgresql://root:secret@127.0.0.1:${PORT}/$1" DATABASE_SCHEMA="$2" \
    java -jar "$JAR"
}

# flyway <goal> <db> <schema> <role>
flyway() {
  echo "==> flyway $1"
  local locations="filesystem:$MIGRATIONS/common"
  [[ "$4" == issuer ]] && locations+=",filesystem:$MIGRATIONS/identity"
  "$ROOT/mvnw" -q -f "$ROOT/ci/flyway/pom.xml" "flyway:$1" \
    -Dflyway.url="jdbc:postgresql://127.0.0.1:${PORT}/$2" -Dflyway.user=root -Dflyway.password=secret \
    -Dflyway.schemas="$3" -Dflyway.locations="$locations"
}

dump() {
  docker exec "$CONTAINER" pg_dump -U root -d "$1" --schema-only --no-owner --schema="$2" \
    | grep -v '^\\\(un\)\?restrict ' >"$3"
}

if [[ "$MODE" == smoke ]]; then
  psql postgres "CREATE DATABASE smoke"
  migrate smoke public issuer
  exit 0
fi

for schema in public tenant; do
  for role in issuer verifier; do
    db="${schema}_${role}"
    psql postgres "CREATE DATABASE $db"
    migrate "$db" "$schema" "$role"
    flyway validate "$db" "$schema" "$role"
    dump "$db" "$schema" "$STAGE/$db.first.sql"
    identity="$(psql "$db" "SELECT count(*) FROM pg_tables WHERE schemaname = '$schema' AND tablename = 'users'")"
    expected=1
    [[ "$role" == verifier ]] && expected=0
    [[ "$identity" == "$expected" ]] || { echo "$db：users 表数量 $identity，应为 $expected" >&2; exit 1; }
    if [[ "$schema" != public ]]; then
      leaked="$(psql "$db" "SELECT string_agg(tablename, ',') FROM pg_tables WHERE schemaname = 'public'")"
      [[ -z "$leaked" ]] || { echo "$db：public 下出现表 $leaked" >&2; exit 1; }
    fi
    flyway clean "$db" "$schema" "$role"
    left="$(psql "$db" "SELECT string_agg(tablename, ',') FROM pg_tables WHERE schemaname = '$schema'")"
    [[ -z "$left" ]] || { echo "$db：flyway clean 后 $schema 仍有表 $left" >&2; exit 1; }
    migrate "$db" "$schema" "$role"
    dump "$db" "$schema" "$STAGE/$db.second.sql"
    diff -u "$STAGE/$db.first.sql" "$STAGE/$db.second.sql"
  done
done
echo "==> 迁移校验通过"
