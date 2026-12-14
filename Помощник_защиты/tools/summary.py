"""Сводка прогона: читает JUnit XML (pytest и Gradle) и печатает, что проверено и с каким итогом.

Запуск: python3 summary.py <pytest.xml> <каталог с TEST-*.xml Gradle> [<summary.md>]
Код возврата 0 — все тесты пройдены и ни один не пропущен.
"""
import sys
import xml.etree.ElementTree as ET
from collections import defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from test_map import ANDROID, SERVER, T_TITLES, MANUAL_DONE, MANUAL_TODO  # noqa: E402

GREEN, RED, YELLOW, BOLD, DIM, RESET = "\033[32m", "\033[31m", "\033[33m", "\033[1m", "\033[2m", "\033[0m"
if not sys.stdout.isatty():
    GREEN = RED = YELLOW = BOLD = DIM = RESET = ""


def cases(xml_files):
    for f in xml_files:
        for tc in ET.parse(f).getroot().iter("testcase"):
            status = "passed"
            if tc.find("failure") is not None or tc.find("error") is not None:
                status = "failed"
            elif tc.find("skipped") is not None:
                status = "skipped"
            yield tc.get("classname", ""), tc.get("name", ""), float(tc.get("time", 0) or 0), status


def main():
    pytest_xml, gradle_dir = Path(sys.argv[1]), Path(sys.argv[2])
    md_out = Path(sys.argv[3]) if len(sys.argv) > 3 else None
    rows = []  # (набор, тест, Т, TC, что, статус, время)
    if pytest_xml.exists():
        for cls, name, t, st in cases([pytest_xml]):
            T, tc, what = SERVER.get(name, ("?", "—", "нет в справочнике test_map.py"))
            rows.append(("Сервер: pytest (REST API)", name, T, tc, what, st, t))
    for cls, name, t, st in cases(sorted(gradle_dir.glob("TEST-*.xml"))):
        short = cls.rsplit(".", 1)[-1]
        T, tc, what = ANDROID.get((short, name), ("?", "—", "нет в справочнике test_map.py"))
        suite = ("Клиент: сквозные с сервером" if short == "ServerIntegrationTest"
                 else "Клиент: интерфейс (регрессия D-09)" if short == "ProfileFieldsTest"
                 else "Клиент: ядро (JUnit)")
        rows.append((suite, f"{short}.{name}", T, tc, what, st, t))

    mark = {"passed": f"{GREEN}✔ пройден{RESET}", "failed": f"{RED}✘ УПАЛ{RESET}", "skipped": f"{YELLOW}– пропущен{RESET}"}
    md = ["# Сводка прогона автотестов WarmUp Time", ""]
    by_suite = defaultdict(list)
    for r in rows:
        by_suite[r[0]].append(r)
    order = ["Клиент: ядро (JUnit)", "Клиент: интерфейс (регрессия D-09)", "Клиент: сквозные с сервером", "Сервер: pytest (REST API)"]
    for suite in order:
        items = by_suite.get(suite, [])
        if not items:
            continue
        ok = sum(1 for r in items if r[5] == "passed")
        print(f"\n{BOLD}{suite} — {ok} из {len(items)}{RESET}")
        md += [f"## {suite} — {ok} из {len(items)}", "", "| Итог | Тест | Т | Случаи | Что проверяет |", "|---|---|---|---|---|"]
        for _, name, T, tc, what, st, t in sorted(items, key=lambda r: (r[2], r[3], r[1])):
            print(f"  {mark[st]}  {name:<58} {DIM}{T:<6} {tc}{RESET}")
            print(f"           {DIM}{what}{RESET}")
            md.append(f"| {'✔' if st == 'passed' else '✘' if st == 'failed' else '–'} | `{name}` | {T} | {tc} | {what} |")
        md.append("")

    # Свод по тестам документа (Т1–Т10)
    per_t = defaultdict(lambda: [0, 0])
    for r in rows:
        for T in r[2].split(", "):
            per_t[T][1] += 1
            per_t[T][0] += r[5] == "passed"
    print(f"\n{BOLD}По тестам документа «Спецификации и сценарии тестов»{RESET}")
    md += ["## По тестам документа «Спецификации и сценарии тестов»", "", "| Тест | Автотестов | Пройдено |", "|---|---|---|"]
    for T in sorted(per_t, key=lambda x: int(x[1:]) if x[1:].isdigit() else 99):
        ok, n = per_t[T]
        print(f"  {T:<4} {T_TITLES.get(T, ''):<45} {ok}/{n}")
        md.append(f"| {T} {T_TITLES.get(T, '')} | {n} | {ok} |")

    total = len(rows)
    passed = sum(r[5] == "passed" for r in rows)
    failed = sum(r[5] == "failed" for r in rows)
    skipped = sum(r[5] == "skipped" for r in rows)
    secs = sum(r[6] for r in rows)
    colour = GREEN if passed == total and total else RED
    print(f"\n{BOLD}{colour}ИТОГО: {passed} из {total} пройдено, упало {failed}, пропущено {skipped} "
          f"(время тестов {secs:.1f} с){RESET}")
    print(f"{DIM}Ручные проверки — не автотесты: по отчёту о тестировании 17 выполнено "
          f"({', '.join(MANUAL_DONE)}), 14 запланировано на стабилизацию и пилот — см. README.md{RESET}")
    md += ["", f"**Итого: {passed} из {total} пройдено, упало {failed}, пропущено {skipped}.**"]
    if md_out:
        md_out.write_text("\n".join(md) + "\n", encoding="utf-8")
    return 0 if total and passed == total else 1


if __name__ == "__main__":
    sys.exit(main())
