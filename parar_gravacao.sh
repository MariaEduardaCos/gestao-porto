#!/usr/bin/env bash
set -euo pipefail
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
RUNTIME_DIR="$ROOT_DIR/.runtime/gravacao"
PG_BIN="${LINEUP_PG_BIN:-/usr/lib/postgresql/14/bin}"
if [[ -f "$RUNTIME_DIR/backend.pid" ]]; then
  LINEUP_PID="$(cat "$RUNTIME_DIR/backend.pid")"
  # Nunca encerra outro programa que reutilize um PID antigo.
  if [[ -r "/proc/$LINEUP_PID/cmdline" ]] && [[ "$(readlink "/proc/$LINEUP_PID/cwd" || true)" == "$ROOT_DIR/LineupBackend" ]] && tr '\0' ' ' < "/proc/$LINEUP_PID/cmdline" | grep -q 'spring-boot:run'; then
    pkill -TERM -P "$LINEUP_PID" 2>/dev/null || true
    kill -TERM "$LINEUP_PID" 2>/dev/null || true
  fi
fi
if [[ -f "$RUNTIME_DIR/pgdata/PG_VERSION" ]] && "$PG_BIN/pg_ctl" -D "$RUNTIME_DIR/pgdata" status > /dev/null 2>&1; then
  "$PG_BIN/pg_ctl" -D "$RUNTIME_DIR/pgdata" -m fast stop
fi
printf 'Ambiente de gravação encerrado. Os dados foram preservados.\n'
