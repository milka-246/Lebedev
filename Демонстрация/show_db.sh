#!/usr/bin/env bash
# Просмотр базы демонстрационного сервера.
#   ./show_db.sh              обзор
#   ./show_db.sh all          всё
#   ./show_db.sh user EMAIL   один пользователь
#   ./show_db.sh save         запомнить состояние до демонстрации
#   ./show_db.sh diff         что изменилось после снимка
#   ./show_db.sh watch        печатать изменения вживую (Ctrl+C — выход)
HERE="$(cd "$(dirname "$0")" && pwd)"
PY="$HERE/../server/.venv/bin/python"
[ -x "$PY" ] || { echo "Нет окружения сервера — сначала запустите ./start_demo.sh"; exit 1; }
exec "$PY" -I "$HERE/tools/show_db.py" "$@"
