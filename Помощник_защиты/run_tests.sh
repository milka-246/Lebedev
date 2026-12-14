#!/usr/bin/env bash
# Прогон всех 62 автотестов WarmUp Time с итоговой сводкой.
#
#   ./run_tests.sh            сервер для сквозных тестов поднимается сам (uvicorn + SQLite во временной папке)
#   ./run_tests.sh --docker   сквозные тесты против стенда docker compose (PostgreSQL), как в отчёте о тестировании
#   ./run_tests.sh --server-only | --android-only   прогнать одну часть
#
# Отчёты: reports/ (pytest.xml, gradle/*.xml, summary.md, логи).
set -uo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
REPORTS="$HERE/reports"
PORT=8765
MODE=local; RUN_SERVER=1; RUN_ANDROID=1
for a in "$@"; do
  case "$a" in
    --docker) MODE=docker; PORT=8000 ;;
    --server-only) RUN_ANDROID=0 ;;
    --android-only) RUN_SERVER=0 ;;
    -h|--help) sed -n 2,9p "$0"; exit 0 ;;
    *) echo "Неизвестный параметр: $a"; exit 2 ;;
  esac
done

B=$'\033[1m'; G=$'\033[32m'; R=$'\033[31m'; N=$'\033[0m'
step() { echo; echo "${B}━━ $* ━━${N}"; }
die()  { echo "${R}$*${N}"; exit 1; }

rm -rf "$REPORTS"; mkdir -p "$REPORTS/gradle"
SERVER_PID=""; TMPDB=""
cleanup() {
  [ -n "$SERVER_PID" ] && kill "$SERVER_PID" 2>/dev/null && wait "$SERVER_PID" 2>/dev/null
  [ -n "$TMPDB" ] && rm -rf "$TMPDB"
}
trap cleanup EXIT

# --- 0. Окружение ---------------------------------------------------------------------------
step "0. Окружение"
VENV="$ROOT/server/.venv"
if [ ! -x "$VENV/bin/python" ]; then
  echo "Создаю виртуальное окружение сервера…"
  python3 -m venv "$VENV" && "$VENV/bin/pip" install -q -r "$ROOT/server/requirements-dev.txt" || die "Не удалось установить зависимости сервера"
fi
echo "Python сервера: $("$VENV/bin/python" --version)"
if [ -z "${JAVA_HOME:-}" ] || ! "$JAVA_HOME/bin/java" -version 2>&1 | grep -q '"21'; then
  for j in "$HOME/.jdks/jdk-21.0.13+9" "$HOME"/.jdks/jdk-21* /usr/lib/jvm/java-21*; do
    [ -x "$j/bin/java" ] && export JAVA_HOME="$j" && break
  done
fi
[ "$RUN_ANDROID" = 1 ] && { [ -n "${JAVA_HOME:-}" ] || die "Нужен JDK 21 (Gradle 8.9 не работает на Java 25)"; echo "JDK: $JAVA_HOME"; }

# --- 1. Тесты REST API ----------------------------------------------------------------------
if [ "$RUN_SERVER" = 1 ]; then
  step "1. Сервер: 24 теста REST API по матрице доступа (pytest, SQLite в памяти)"
  ( cd "$ROOT/server" && "$VENV/bin/python" -m pytest -v -p no:cacheprovider -W ignore::DeprecationWarning \
      --junitxml="$REPORTS/pytest.xml" tests ) 2>&1 | tee "$REPORTS/pytest.log" | grep -E "PASSED|FAILED|ERROR|passed|failed"
fi

# --- 2. Сервер для сквозных тестов ---------------------------------------------------------
SERVER_URL=""
if [ "$RUN_ANDROID" = 1 ]; then
  if [ "$MODE" = docker ]; then
    step "2. Стенд docker compose (PostgreSQL 16 + сервер, демо-данные)"
    ( cd "$ROOT" && docker compose up -d --build ) >"$REPORTS/docker.log" 2>&1 || die "docker compose не запустился, см. reports/docker.log"
  else
    step "2. Временный сервер для сквозных тестов: uvicorn :$PORT, SQLite, демо-данные"
    TMPDB="$(mktemp -d)"
    ( cd "$ROOT/server" && DATABASE_URL="sqlite:///$TMPDB/warmup.db" SEED_DEMO=true \
        exec "$VENV/bin/uvicorn" app.main:app --host 127.0.0.1 --port "$PORT" ) >"$REPORTS/server.log" 2>&1 &
    SERVER_PID=$!
  fi
  SERVER_URL="http://127.0.0.1:$PORT"
  for _ in $(seq 1 60); do
    curl -fsS "$SERVER_URL/api/v1/health" >/dev/null 2>&1 && break; sleep 1
  done
  curl -fsS "$SERVER_URL/api/v1/health" >/dev/null 2>&1 || die "Сервер не ответил на /api/v1/health, см. reports/server.log"
  echo "Сервер готов: $SERVER_URL/api/v1/health → $(curl -fsS "$SERVER_URL/api/v1/health")"

  # --- 3. Тесты клиента ---------------------------------------------------------------------
  step "3. Клиент: 31 тест ядра + 5 регрессии D-09 + 2 сквозных с сервером (JUnit, Gradle)"
  ( cd "$ROOT/android" && ./gradlew cleanTestDebugUnitTest testDebugUnitTest --console=plain -q \
      -PwarmupServer="$SERVER_URL" ) >"$REPORTS/gradle.log" 2>&1
  GRADLE_RC=$?
  cp "$ROOT"/android/app/build/test-results/testDebugUnitTest/TEST-*.xml "$REPORTS/gradle/" 2>/dev/null
  [ $GRADLE_RC -ne 0 ] && echo "${R}Gradle завершился с ошибкой — подробности в reports/gradle.log${N}"
  cp -r "$ROOT/android/app/build/reports/tests/testDebugUnitTest" "$REPORTS/gradle-html" 2>/dev/null
fi

# --- 4. Сводка -----------------------------------------------------------------------------
step "4. Сводка: что проверено и с каким итогом"
python3 "$HERE/tools/summary.py" "$REPORTS/pytest.xml" "$REPORTS/gradle" "$REPORTS/summary.md"
RC=$?
echo
echo "Отчёты: $REPORTS/summary.md, HTML-отчёт Gradle: $REPORTS/gradle-html/index.html"
[ "$MODE" = docker ] && echo "Стенд оставлен запущенным; остановить: (cd \"$ROOT\" && docker compose down)"
exit $RC
