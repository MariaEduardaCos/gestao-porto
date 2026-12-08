#!/usr/bin/env bash
set -euo pipefail
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
RUNTIME_DIR="$ROOT_DIR/.runtime/gravacao"
PG_BIN="${LINEUP_PG_BIN:-/usr/lib/postgresql/14/bin}"
PG_PORT="${LINEUP_PG_PORT:-5545}"
PG_USER="$(id -un)"
JAVA_DIR="${LINEUP_JAVA_HOME:-$HOME/.local/opt/jdk-25}"
MAVEN_BIN="${LINEUP_MAVEN:-$HOME/.local/opt/apache-maven-3.9.6/bin/mvn}"
JDBC_URL="jdbc:postgresql://127.0.0.1:$PG_PORT/lineup_gravacao"
# Diagnóstico opcional por sessão: não altera parâmetros globais nem os cadastros.
if [[ "${LINEUP_SQL_DIAGNOSTICS:-0}" == 1 ]]; then
  JDBC_URL+='?ApplicationName=lineup-exclusao-diagnostico&options=-c%20log_min_duration_statement%3D0%20-c%20log_lock_waits%3Don%20-c%20deadlock_timeout%3D100ms'
fi
if [[ -f "$RUNTIME_DIR/backend.pid" ]]; then
  PREVIOUS_PID="$(cat "$RUNTIME_DIR/backend.pid")"
  if [[ -r "/proc/$PREVIOUS_PID/cmdline" ]] && [[ "$(readlink "/proc/$PREVIOUS_PID/cwd" || true)" == "$ROOT_DIR/LineupBackend" ]] && tr '\0' ' ' < "/proc/$PREVIOUS_PID/cmdline" | grep -q 'spring-boot:run'; then
    printf 'O backend da gravação já está ativo em http://localhost:8080.\n'
    exit 0
  fi
fi
mkdir -p "$RUNTIME_DIR/socket"
if [[ ! -f "$RUNTIME_DIR/pgdata/PG_VERSION" ]]; then
  "$PG_BIN/initdb" -D "$RUNTIME_DIR/pgdata" -A trust --no-locale -E UTF8 > "$RUNTIME_DIR/initdb.log"
fi
if ! "$PG_BIN/pg_ctl" -D "$RUNTIME_DIR/pgdata" status > /dev/null 2>&1; then
  "$PG_BIN/pg_ctl" -D "$RUNTIME_DIR/pgdata" -l "$RUNTIME_DIR/postgres.log" -o "-p $PG_PORT -h 127.0.0.1 -k $RUNTIME_DIR/socket -c shared_buffers=32MB -c max_connections=20" start
fi
if [[ "$("$PG_BIN/psql" -h 127.0.0.1 -p "$PG_PORT" -U "$PG_USER" -d postgres -tAc "SELECT 1 FROM pg_database WHERE datname='lineup_gravacao'")" != 1 ]]; then
  "$PG_BIN/createdb" -h 127.0.0.1 -p "$PG_PORT" -U "$PG_USER" lineup_gravacao
fi
# Identifica somente o processo deste ambiente para o script de parada.
printf '%s\n' "$$" > "$RUNTIME_DIR/backend.pid"
printf '\nBackend da gravação: http://localhost:8080\nBanco exclusivo: lineup_gravacao, porta %s\nLogs: %s/LineupBackend/logs/http_requests.log\nCtrl+C encerra o servidor; os dados permanecem.\n\n' "$PG_PORT" "$ROOT_DIR"
cd "$ROOT_DIR/LineupBackend"
exec env JAVA_HOME="$JAVA_DIR" MAVEN_OPTS='-Xmx256m -XX:+UseSerialGC' "$MAVEN_BIN" -q spring-boot:run \
  -Dspring-boot.run.jvmArguments='-Xms64m -Xmx384m -XX:+UseSerialGC' \
  "-Dspring-boot.run.arguments=--server.port=8080 --spring.datasource.url=$JDBC_URL --spring.datasource.username=$PG_USER --spring.datasource.password= --logging.http.dir=logs"
