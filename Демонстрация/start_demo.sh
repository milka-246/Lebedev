#!/usr/bin/env bash
# Демонстрация WarmUp Time на телефоне: сервер с демо-данными + проброс порта через USB.
#
#   ./start_demo.sh             сервер (SQLite в data/demo.db, данные сохраняются между запусками)
#   ./start_demo.sh --reset     начать с чистых демо-данных (старая база удаляется)
#   ./start_demo.sh --docker    сервер и PostgreSQL 16 через docker compose (как стенд из документов)
#   ./start_demo.sh --install   перед стартом собрать и поставить приложение на телефон (com.warmuptime.cs)
#
# На телефоне в поле «Адрес сервера» ввести: http://localhost:8000
# Веб-панель администратора на ПК: http://localhost:8000/admin/
# Остановить: Ctrl+C.
set -uo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
PORT=8000
APP_ID="com.warmuptime.cs"          # клиент-серверная версия; прототип com.warmuptime.app не трогаем
MODE=local; RESET=0; INSTALL=0
for a in "$@"; do
  case "$a" in
    --reset) RESET=1 ;;
    --docker) MODE=docker ;;
    --install) INSTALL=1 ;;
    -h|--help) sed -n 2,12p "$0"; exit 0 ;;
    *) echo "Неизвестный параметр: $a"; exit 2 ;;
  esac
done

B=$'\033[1m'; G=$'\033[32m'; Y=$'\033[33m'; R=$'\033[31m'; N=$'\033[0m'
say()  { echo "${B}▶ $*${N}"; }
ok()   { echo "  ${G}✔ $*${N}"; }
warn() { echo "  ${Y}! $*${N}"; }
die()  { echo "  ${R}✘ $*${N}"; exit 1; }

ADB="${ADB:-$(command -v adb || echo "$HOME/Android/Sdk/platform-tools/adb")}"
[ -x "$ADB" ] || die "adb не найден (ожидался $HOME/Android/Sdk/platform-tools/adb)"

# --- 1. Телефон ------------------------------------------------------------------------------
say "1. Телефон по USB"
"$ADB" start-server >/dev/null 2>&1
wait_device() {
  for _ in $(seq 1 60); do
    st="$("$ADB" get-state 2>/dev/null)"
    [ "$st" = device ] && return 0
    if "$ADB" devices | grep -q unauthorized; then
      warn "Телефон не доверяет этому ПК: разблокируйте его и нажмите «Разрешить» в окне «Отладка по USB»"
    else
      warn "Телефон не найден: подключите кабель и включите «Отладку по USB» (Настройки → Для разработчиков)"
    fi
    sleep 3
  done
  return 1
}
wait_device || die "Телефон так и не подключился"
MODEL="$("$ADB" shell getprop ro.product.model 2>/dev/null | tr -d '\r')"
ANDROID="$("$ADB" shell getprop ro.build.version.release 2>/dev/null | tr -d '\r')"
ok "Подключён: $MODEL, Android $ANDROID"

if [ "$INSTALL" = 1 ]; then
  say "Сборка и установка $APP_ID"
  JAVA_HOME="${JAVA_HOME:-}"
  for j in "$HOME/.jdks/jdk-21.0.13+9" "$HOME"/.jdks/jdk-21*; do [ -x "$j/bin/java" ] && JAVA_HOME="$j" && break; done
  export JAVA_HOME
  ( cd "$ROOT/android" && ./gradlew installDebug --console=plain -q ) || die "Сборка или установка не удалась"
fi
if "$ADB" shell pm list packages 2>/dev/null | tr -d '\r' | grep -qx "package:$APP_ID"; then
  VER="$("$ADB" shell dumpsys package "$APP_ID" 2>/dev/null | grep -m1 versionName | tr -d '\r ' | cut -d= -f2)"
  ok "Приложение $APP_ID установлено (версия $VER)"
else
  warn "Приложение $APP_ID не установлено — запустите: ./start_demo.sh --install"
fi

"$ADB" reverse "tcp:$PORT" "tcp:$PORT" >/dev/null || die "Не удалось пробросить порт (adb reverse)"
ok "Порт проброшен: на телефоне http://localhost:$PORT → этот ПК :$PORT"

# Если кабель переподключат — проброс восстановится сам.
( while sleep 5; do
    [ "$("$ADB" get-state 2>/dev/null)" = device ] && "$ADB" reverse "tcp:$PORT" "tcp:$PORT" >/dev/null 2>&1
  done ) &
KEEPER=$!
trap 'kill $KEEPER 2>/dev/null; echo; echo "Сервер остановлен."' EXIT

# --- 2. Сервер ------------------------------------------------------------------------------
say "2. Сервер WarmUp Time"
if ss -ltn 2>/dev/null | grep -q ":$PORT "; then
  die "Порт $PORT уже занят (возможно, сервер уже запущен в другом окне или docker compose)"
fi
mkdir -p "$HERE/data"
if [ "$MODE" = docker ]; then
  DB_URL="postgresql+psycopg://warmup:warmup@localhost:5433/warmup"
  if [ "$RESET" = 1 ]; then ( cd "$ROOT" && docker compose down -v ) >/dev/null 2>&1; fi
  echo "DATABASE_URL=$DB_URL" > "$HERE/data/.demo_env"
  ok "База: PostgreSQL 16 (docker, порт 5433 хоста)"
  echo
  echo "  ${B}На телефоне:${N} адрес сервера ${B}http://localhost:$PORT${N}; учётки — папка «Учётные_записи»"
  echo "  ${B}Веб-панель:${N} http://localhost:$PORT/admin/   ${B}База:${N} ./show_db.sh (в другом окне)"
  echo
  cd "$ROOT" && docker compose up --build
  exit $?
fi

VENV="$ROOT/server/.venv"
if [ ! -x "$VENV/bin/uvicorn" ]; then
  python3 -m venv "$VENV" && "$VENV/bin/pip" install -q -r "$ROOT/server/requirements.txt" || die "Не удалось установить зависимости сервера"
fi
DB_FILE="$HERE/data/demo.db"
if [ "$RESET" = 1 ] && [ -f "$DB_FILE" ]; then
  mv "$DB_FILE" "$DB_FILE.$(date +%Y%m%d-%H%M%S).bak"; ok "Старая база сохранена как data/demo.db.*.bak"
fi
DB_URL="sqlite:///$DB_FILE"
echo "DATABASE_URL=$DB_URL" > "$HERE/data/.demo_env"
[ -f "$DB_FILE" ] && ok "База: $DB_FILE (продолжаем с прошлыми изменениями; --reset — начать заново)" \
                  || ok "База: $DB_FILE (новая, будут созданы демо-данные)"

echo
echo "  ${B}На телефоне:${N}  адрес сервера ${B}http://localhost:$PORT${N}, учётки — папка «Учётные_записи»"
echo "  ${B}Веб-панель:${N}   http://localhost:$PORT/admin/   (admin@warmup.local)"
echo "  ${B}Документация API:${N} http://localhost:$PORT/docs"
echo "  ${B}База данных:${N}  в другом окне ./show_db.sh  (save / diff / watch — см. README)"
echo "  Ниже — журнал запросов: видно каждое обращение телефона к серверу. Остановить: Ctrl+C"
echo
cd "$ROOT/server" && DATABASE_URL="$DB_URL" SEED_DEMO=true \
  "$VENV/bin/uvicorn" app.main:app --host 0.0.0.0 --port "$PORT"
