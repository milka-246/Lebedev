"""Просмотр базы WarmUp Time для демонстрации: что лежит на сервере и что изменилось.

  show_db.py                 обзор: учётки, профили, связи, комплексы, последние сессии и реакции
  show_db.py all             всё, включая справочник упражнений и все сессии
  show_db.py user EMAIL      всё про одного пользователя
  show_db.py save [имя]      запомнить текущее состояние (снимок)
  show_db.py diff [имя]      показать, что изменилось с момента снимка
  show_db.py watch [сек]     следить за базой и печатать каждое изменение, пока не нажат Ctrl+C

Адрес базы берётся из DATABASE_URL (его записывает start_demo.sh в data/.demo_env).
Работает и с SQLite, и с PostgreSQL. Только читает базу, ничего не меняет.
"""
import json
import os
import sys
import time
from datetime import datetime, timezone
from pathlib import Path

from sqlalchemy import create_engine, text

HERE = Path(__file__).resolve().parent.parent
SNAP_DIR = HERE / "data" / "snapshots"
TTY = sys.stdout.isatty()


def c(code, s):
    return f"\033[{code}m{s}\033[0m" if TTY else s


BOLD, DIM, GREEN, RED, YELLOW, CYAN = "1", "2", "32", "31", "33", "36"

ROLE = {"user": "пользователь", "coach": "тренер", "doctor": "врач", "admin": "админ"}


def fmt_time(v):
    if v is None:
        return "—"
    if isinstance(v, str):
        try:
            v = datetime.fromisoformat(v.replace("Z", "+00:00"))
        except ValueError:
            return v
    if isinstance(v, datetime):
        if v.tzinfo is None:
            v = v.replace(tzinfo=timezone.utc)
        return v.astimezone().strftime("%d.%m %H:%M:%S")
    return str(v)


def val(v):
    if v is None:
        return "—"
    if isinstance(v, bool):
        return "да" if v else "нет"
    if isinstance(v, float):
        return f"{v:g}"
    if isinstance(v, datetime):
        return fmt_time(v)
    if hasattr(v, "isoformat"):
        return v.isoformat()
    return str(v)


# Каждая таблица: (заголовок, SQL, ключ строки, колонки для показа)
TABLES = {
    "users": ("Учётные записи (users)", """
        SELECT u.id, u.email, u.role, u.first_name || ' ' || u.last_name AS name, u.is_active, u.created_at
        FROM users u ORDER BY u.id""", ("id",),
        [("id", "id"), ("email", "email"), ("role", "роль"), ("name", "имя"), ("is_active", "активна"),
         ("created_at", "создана")]),
    "user_profiles": ("Профили (user_profiles)", """
        SELECT u.email, p.max_sitting_limit_minutes AS limit_min, p.weight_kg, p.height_cm, p.birth_date,
               p.goals, p.medical_restrictions, p.updated_at
        FROM user_profiles p JOIN users u ON u.id = p.user_id ORDER BY u.id""", ("email",),
        [("email", "пользователь"), ("limit_min", "лимит, мин"), ("weight_kg", "вес"), ("height_cm", "рост"),
         ("birth_date", "рождён"), ("goals", "цели"), ("medical_restrictions", "мед. ограничения"),
         ("updated_at", "изменён")]),
    "user_connections": ("Связи клиент ↔ специалист (user_connections)", """
        SELECT c.id, u.email AS client, s.email AS specialist, s.role AS spec_role, c.status, c.created_at
        FROM user_connections c JOIN users u ON u.id = c.user_id JOIN users s ON s.id = c.specialist_id
        ORDER BY c.id""", ("id",),
        [("id", "id"), ("client", "клиент"), ("specialist", "специалист"), ("spec_role", "роль"),
         ("status", "статус"), ("created_at", "запрос от")]),
    "workouts": ("Комплексы (workouts + workout_exercises)", """
        SELECT w.id, w.title, w.type, cu.email AS creator, au.email AS assigned_to, w.created_at
        FROM workouts w LEFT JOIN users cu ON cu.id = w.creator_id LEFT JOIN users au ON au.id = w.assigned_to_user_id
        ORDER BY w.id""", ("id",),
        [("id", "id"), ("title", "название"), ("type", "тип"), ("creator", "автор"), ("assigned_to", "кому"),
         ("exercises", "упражнения по порядку")]),
    "exercises": ("Справочник упражнений (exercises)", """
        SELECT e.id, e.title, e.duration_sec, e.difficulty_level FROM exercises e ORDER BY e.id""", ("id",),
        [("id", "id"), ("title", "название"), ("duration_sec", "сек"), ("difficulty_level", "сложность")]),
    "activity_sessions": ("Сессии сидения (activity_sessions)", """
        SELECT a.id, u.email, a.start_time, a.end_time, a.sitting_duration_minutes AS minutes, a.steps_count AS steps,
               a.status
        FROM activity_sessions a JOIN users u ON u.id = a.user_id ORDER BY a.start_time""", ("id",),
        [("id", "id"), ("email", "пользователь"), ("start_time", "начало"), ("end_time", "конец"),
         ("minutes", "мин"), ("steps", "шаги"), ("status", "статус")]),
    "breaks_log": ("Реакции на напоминания и разминки (breaks_log)", """
        SELECT b.id, u.email, b.triggered_at, b.response_status, b.actual_duration_sec AS duration, w.title AS workout
        FROM breaks_log b JOIN users u ON u.id = b.user_id LEFT JOIN workouts w ON w.id = b.workout_id
        ORDER BY b.triggered_at""", ("id",),
        [("id", "id"), ("email", "пользователь"), ("triggered_at", "время"), ("response_status", "реакция"),
         ("duration", "длит., с"), ("workout", "комплекс")]),
}


def engine():
    url = os.environ.get("DATABASE_URL")
    if not url:
        env = HERE / "data" / ".demo_env"
        if env.exists():
            for line in env.read_text().splitlines():
                if line.startswith("DATABASE_URL="):
                    url = line.split("=", 1)[1].strip()
    url = url or f"sqlite:///{HERE / 'data' / 'demo.db'}"
    if url.startswith("sqlite:///") and not Path(url[10:]).exists():
        sys.exit(f"База {url[10:]} ещё не создана — сначала запустите ./start_demo.sh")
    return create_engine(url)


def load(conn):
    """Снимок базы: {таблица: {ключ: {поле: строка}}}."""
    snap = {}
    ex = {}
    for wid, pos, title in conn.execute(text(
            "SELECT we.workout_id, we.position, e.title FROM workout_exercises we "
            "JOIN exercises e ON e.id = we.exercise_id ORDER BY we.workout_id, we.position")):
        ex.setdefault(wid, []).append(title)
    for name, (_, sql, key, cols) in TABLES.items():
        rows = {}
        for r in conn.execute(text(sql)).mappings():
            d = dict(r)
            if name == "workouts":
                d["exercises"] = ", ".join(ex.get(d["id"], []))
            if "role" in d:
                d["role"] = ROLE.get(str(d["role"]).split(".")[-1], d["role"])
            for k, v in d.items():
                if k.endswith(("_at", "_time")) or k == "triggered_at":
                    d[k] = fmt_time(v)
                elif k == "is_active":
                    d[k] = "да" if v in (True, 1, "1", "true") else "нет"
                else:
                    d[k] = val(v)
                if isinstance(d[k], str) and "." in d[k] and d[k].split(".")[0] in (
                        "Role", "WorkoutType", "SessionStatus", "BreakResponse", "ConnectionStatus", "Difficulty"):
                    d[k] = d[k].split(".")[1]
            rows["|".join(str(d[k]) for k in key)] = d
        snap[name] = rows
    return snap


def cut(s, n):
    s = str(s)
    return s if len(s) <= n else s[: n - 1] + "…"


def table(title, cols, rows, limit=None, note=None):
    print()
    total = len(rows)
    shown = rows[-limit:] if limit and total > limit else rows
    head = f"{title} — {total}"
    if limit and total > limit:
        head += f" (последние {limit})"
    print(c(BOLD, head))
    if not rows:
        print(c(DIM, "  пусто"))
        return
    maxw = {"goals": 26, "medical_restrictions": 26, "exercises": 60, "title": 38, "workout": 30}
    widths = []
    for k, h in cols:
        w = max([len(h)] + [len(cut(r.get(k, ""), maxw.get(k, 30))) for r in shown])
        widths.append(w)
    print("  " + c(DIM, "  ".join(h.ljust(w) for (k, h), w in zip(cols, widths))))
    for r in shown:
        print("  " + "  ".join(cut(r.get(k, ""), maxw.get(k, 30)).ljust(w) for (k, _), w in zip(cols, widths)))
    if note:
        print(c(DIM, "  " + note))


def overview(snap, everything=False, only_user=None):
    for name, (title, _, _, cols) in TABLES.items():
        rows = list(snap[name].values())
        if only_user:
            fields = ("email", "client", "specialist", "creator", "assigned_to")
            rows = [r for r in rows if only_user in [r.get(f) for f in fields]]
        if name == "exercises" and only_user:
            continue
        if name == "exercises" and not everything:
            print()
            print(c(BOLD, f"{title} — {len(rows)}") + c(DIM, "  (список: show_db.sh all)"))
            continue
        limit = None if (everything or only_user) else {"activity_sessions": 6, "breaks_log": 8}.get(name)
        table(title, cols, rows, limit=limit)
    if not only_user:
        sess = {}
        for r in snap["activity_sessions"].values():
            sess.setdefault(r["email"], [0, 0])
            sess[r["email"]][0] += 1
            sess[r["email"]][1] += int(r["minutes"]) if r["minutes"].isdigit() else 0
        print()
        print(c(BOLD, "Итого сидения по пользователям: ") +
              "; ".join(f"{e}: {n} сессий, {m} мин" for e, (n, m) in sess.items()))


def diff(old, new, stamp=None):
    """Печатает различия; возвращает число изменений."""
    n = 0
    pre = (c(DIM, stamp) + " ") if stamp else "  "
    for name, (title, _, _, cols) in TABLES.items():
        o, nw = old.get(name, {}), new.get(name, {})
        labels = dict(cols)
        short = title.split(" (")[-1].rstrip(")") if "(" in title else name
        for k in nw.keys() - o.keys():
            r = nw[k]
            desc = ", ".join(f"{labels.get(f, f)}={cut(r.get(f), 40)}" for f, _ in cols if f != "id")
            print(pre + c(GREEN, f"+ {short}: ") + desc)
            n += 1
        for k in o.keys() - nw.keys():
            r = o[k]
            desc = ", ".join(f"{labels.get(f, f)}={cut(r.get(f), 40)}" for f, _ in cols[:3])
            print(pre + c(RED, f"− {short}: удалено ") + desc)
            n += 1
        for k in nw.keys() & o.keys():
            ch = [(f, o[k].get(f), nw[k].get(f)) for f, _ in cols if o[k].get(f) != nw[k].get(f)]
            if ch:
                who = nw[k].get("email") or nw[k].get("title") or nw[k].get("client") or f"id {k}"
                if name == "user_connections":
                    who = f"{nw[k]['client']} ↔ {nw[k]['specialist']}"
                parts = "; ".join(f"{labels.get(f, f)}: {c(RED, cut(a, 40))} → {c(GREEN, cut(b, 40))}" for f, a, b in ch)
                print(pre + c(YELLOW, f"~ {short} [{who}]: ") + parts)
                n += 1
    return n


def snap_path(name):
    return SNAP_DIR / f"{name or 'before'}.json"


def main():
    sys.stdout.reconfigure(line_buffering=True)
    args = sys.argv[1:]
    cmd = args[0] if args else "overview"
    eng = engine()
    with eng.connect() as conn:
        snap = load(conn)
    print(c(DIM, f"База: {eng.url.render_as_string(hide_password=True)}   {datetime.now():%d.%m.%Y %H:%M:%S}"))
    if cmd in ("overview", "all"):
        overview(snap, everything=cmd == "all")
    elif cmd == "user":
        if len(args) < 2:
            sys.exit("Укажите email: show_db.sh user user@warmup.local")
        overview(snap, only_user=args[1])
    elif cmd == "save":
        SNAP_DIR.mkdir(parents=True, exist_ok=True)
        p = snap_path(args[1] if len(args) > 1 else None)
        p.write_text(json.dumps(snap, ensure_ascii=False, indent=1), encoding="utf-8")
        counts = ", ".join(f"{k}: {len(v)}" for k, v in snap.items())
        print(c(GREEN, f"✔ Снимок сохранён ({p.name}). ") + counts)
        print(c(DIM, "Теперь меняйте данные на телефоне или в веб-панели, затем: ./show_db.sh diff"))
    elif cmd == "diff":
        p = snap_path(args[1] if len(args) > 1 else None)
        if not p.exists():
            sys.exit(f"Снимка {p.name} нет — сначала ./show_db.sh save")
        old = json.loads(p.read_text(encoding="utf-8"))
        print(c(BOLD, f"Изменения с момента снимка «{p.stem}»:"))
        n = diff(old, snap)
        print(c(BOLD, f"Всего изменений: {n}") if n else c(DIM, "  изменений нет"))
    elif cmd == "watch":
        period = float(args[1]) if len(args) > 1 else 1.5
        print(c(BOLD, "Слежу за базой — делайте действия на телефоне. Ctrl+C — выход.") +
              c(DIM, "  + добавлено  ~ изменено  − удалено"))
        prev = snap
        try:
            while True:
                time.sleep(period)
                with eng.connect() as conn:
                    cur = load(conn)
                diff(prev, cur, stamp=datetime.now().strftime("%H:%M:%S"))
                prev = cur
        except KeyboardInterrupt:
            print()
    else:
        print(__doc__)


if __name__ == "__main__":
    main()
