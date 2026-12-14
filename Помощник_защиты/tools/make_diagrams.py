"""Строит диаграммы «как работает и чем проверено» в папку ../diagrams (SVG; PNG — если установлен cairosvg).

Запуск: python3 tools/make_diagrams.py
Диаграммы деятельности повторяют рисунки 2–7 «Функциональной спецификации», диаграммы классов —
рисунки 9 и 10; поверх нанесены значки автотестов и ручных проверок из «Спецификаций и сценариев тестов».
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from svgdraw import Activity, ClassDiagram, Svg, C, legend, tw, wrap  # noqa: E402

OUT = Path(__file__).resolve().parent.parent / "diagrams"
OUT.mkdir(exist_ok=True)


def A(s):
    return ("auto", s)


def M(s):
    return ("man", s)


def T(s):
    return ("todo", s)


def B(s):
    return ("bug", s)


# =============================================================================================
# Диаграммы деятельности
# =============================================================================================

def uc02():
    d = Activity("UC-02. Напоминание о разминке — как работает и чем проверено",
                 [("Пользователь", 560), ("Приложение (ядро клиента)", 660), ("Сервер", 560)], 2290,
                 top_note="по рис. 3 ФС; тесты Т1–Т4, Т8")
    U, P, S = 0, 1, 2
    d.start("s", P, 100)
    d.action("n1", P, 170, "Раз в 10 с собрать окно датчиков, определить позу и обновить счётчик непрерывного сидения",
             [A("Т1 SitDetectorTest ×5"), A("Т1 LabelAgreementTest"), A("Т2 SittingTrackerTest ×8"),
              T("TC-DET-10 точность на CSV")], w=500)
    d.decision("d1", P, 410, "Встал и прошёлся (перерыв)?", [A("TC-TRK-05, 06, 08")], bside="left")
    d.decision("d2", P, 610, "Лимит достигнут и напоминать можно?",
               [A("TC-REM-01, 04, 05"), A("TC-REM-06, 07")], bside="left")
    d.action("n2", P, 800, "Показать «Пора размяться!» с предложенным комплексом",
             [T("TC-REM-03 на телефоне ≤ 2 мин"), A("выбор комплекса: fullClientScenario")])
    d.decision("d3", U, 1000, "Ответил на уведомление?")
    d.action("n3", P, 985, "Повторить через 10, 20, 30 мин; прежнее напоминание — ignored",
             [A("TC-REM-02"), A("TC-BRK-02"), A("TC-SES-03, TC-BRK-07")])
    d.decision("d4", U, 1200, "Что выбрал?")
    d.action("n4", P, 1200, "Реакция postponed; отсрочка 10 или 60 мин", [A("TC-BRK-01"), A("TC-REM-07")])
    d.action("n5", U, 1390, "Нажать на уведомление — открывается «Разминка» с этим комплексом",
             [T("TC-UC-03 на телефоне")], w=460)
    d.action("n6", U, 1570, "Выполнить упражнения по таймеру и нажать «Завершить»",
             [A("TC-BRK-05 без напоминания")], w=460)
    d.action("n7", P, 1730, "Засчитать перерыв; реакция accepted (с длительностью, если выполнена разминка)",
             [A("TC-BRK-03, 04"), A("TC-SES-01, 02, 04")], w=500)
    d.action("n8", P, 1920, "Поставить сессию и реакцию в офлайн-очередь и отправить пакетом",
             [A("TC-SYN-02 fullClientScenario"), T("TC-SYN-06, 07 без сети")], w=500)
    d.action("n9", S, 2040, "Сохранить сессию и реакцию (повтор не создаёт дубль)",
             [A("TC-SYN-01 test_sessions_table"), A("test_breaks_table"), M("TC-SYN-03 PostgreSQL")], w=470)
    d.end("e", S, 2195)
    loop_x = d.lx[P] + 660 - 32
    d.edge("s.b", "n1.t")
    d.edge("n1.b", "d1.t")
    d.edge("d1.b", "d2.t", label="[нет]")
    d.edge("d1.r", ("x", "n9.cx"), ("y", "n7.cy"), "n7.r", label="[да]")
    d.edge("d2.r", ("x", loop_x), ("y", "n1.cy"), "n1.r", label="[нет]")
    d.edge("d2.b", "n2.t", label="[да]")
    d.edge("n2.l", "d3.t")
    d.edge("d3.r", "n3.l", label="[нет]")
    d.edge("n3.r", ("x", loop_x), ("y", "n1.cy"), "n1.r")
    d.edge("d3.b", "d4.t", label="[да]")
    d.edge("d4.r", "n4.l", label="[отложил]")
    d.edge("n4.r", ("x", loop_x), ("y", "n1.cy"), "n1.r")
    d.edge("d4.b", "n5.t", label="[нажал]")
    d.edge("d4.l", ("x", 24), ("y", "n7.cy"), "n7.l", label="[«Встаю»]", lpos=(34, 1730 + 30))
    d.edge("n5.b", "n6.t")
    d.edge("n6.r", ("x", "n7.cx"), "n7.t")
    d.edge("n7.b", "n8.t")
    d.edge("n8.r", ("x", "n9.cx"), "n9.t")
    d.edge("n9.b", "e.t")
    d.render(OUT / "Д1_Деятельность_UC-02_Напоминание.svg")


def uc01():
    d = Activity("UC-01. Регистрация и первый запуск — как работает и чем проверено",
                 [("Пользователь", 560), ("Приложение", 600), ("Сервер", 600)], 2140,
                 top_note="по рис. 2 ФС; тест Т5, Т12")
    U, P, S = 0, 1, 2
    d.start("s", U, 100)
    d.decision("d1", U, 180, "Есть учётная запись?")
    d.action("n1", P, 195, "Отправить вход: email и пароль", [M("TC-ACC-06 вход на телефоне")])
    d.action("n2", S, 160, "Проверить пароль и блокировку, выдать токен и профиль",
             [A("TC-ACC-04 test_wrong_password…"), A("TC-ACC-05 текст ошибки"), A("TC-ACC-07 блокировка"),
              A("TC-ACC-08 новый пароль")], w=500)
    d.action("n3", U, 400, "Ввести адрес сервера, email, пароль, имя, выбрать роль", w=460)
    d.action("n4", P, 600, "Отправить запрос регистрации")
    d.decision("d2", P, 760, "Сервер ответил?")
    d.action("n5", U, 760, "Увидеть сообщение об ошибке (данные формы сохранены)", w=460)
    d.decision("d3", S, 930, "Email свободен, роль не admin?",
               [A("TC-ACC-02 admin → 403"), A("TC-ACC-03 дубль → 409")], bside="left", w=360)
    d.action("n6", U, 940, "Увидеть «Пользователь с таким email уже есть»", w=460)
    d.action("n7", S, 1150, "Создать учётную запись и профиль с лимитом 30 мин, выдать токен",
             [A("TC-ACC-01 test_register_and_login"), A("TC-UC-02 fullClientScenario")], w=500)
    d.action("n8", U, 1340, "Указать дату рождения и пол, выбрать лимит сидения (первый запуск)", w=460)
    d.action("n9", P, 1500, "Сохранить профиль на телефоне и сразу отправить на сервер",
             [A("TC-LIM-06 updated_at"), M("TC-LIM-01, 02")])
    d.action("n10", S, 1660, "Сохранить профиль", [A("TC-ACL-02…04 test_profiles_table")])
    d.action("n11", U, 1800, "Выдать разрешения и нажать «Начать отслеживание»", w=460)
    d.action("n12", P, 1940, "Запустить фоновое отслеживание (MonitorService)", [T("TC-NFR-04, 05")])
    d.end("e", P, 2075)
    d.edge("s.b", "d1.t")
    d.edge("d1.r", "n1.l", label="[да]")
    d.edge("n1.r", "n2.l")
    d.edge("d1.b", "n3.t", label="[нет]")
    d.edge("n3.r", ("x", "n4.cx"), "n4.t")
    d.edge("n4.b", "d2.t")
    d.edge("d2.l", "n5.r", label="[нет]")
    d.edge("d2.r", ("x", "d3.cx"), "d3.t", label="[да]")
    d.edge("d3.l", "n6.r", label="[нет]")
    d.edge("n5.l", ("x", 22), ("y", "n3.cy"), "n3.l")
    d.edge("n6.l", ("x", 22), ("y", "n3.cy"), "n3.l")
    d.edge("d3.b", "n7.t", label="[да]")
    d.edge("n7.l", ("x", "n8.cx"), "n8.t")
    d.edge("n8.r", ("x", "n9.cx"), "n9.t")
    d.edge("n9.r", ("x", "n10.cx"), "n10.t")
    d.edge("n10.l", ("x", "n11.cx"), "n11.t")
    d.edge("n2.r", ("x", d.width - 24), ("y", "n11.cy"), "n11.r", label="[вход: первый запуск пропускается]",
           lpos=(d.lx[1] + 80, 1800 + 24))
    d.edge("n11.b", ("y", 1940 + 45), "n12.l")
    d.edge("n12.b", "e.t")
    d.render(OUT / "Д2_Деятельность_UC-01_Регистрация.svg")


def uc03():
    d = Activity("UC-03. Изменение лимита сидения — как работает и чем проверено",
                 [("Пользователь", 520), ("Приложение", 600), ("Сервер", 560), ("Врач", 520)], 1900,
                 top_note="по рис. 4 ФС; тест Т9 (ошибки D-01, D-08, D-09 найдены здесь)")
    U, P, S, D = 0, 1, 2, 3
    d.start("s", U, 100)
    d.start("s2", D, 100)
    d.action("n1", U, 190, "Выбрать лимит в «Настройках»: 30/45/60/90 мин или ползунок 15–120",
             [M("TC-LIM-01, 02 ≤ 3 с")], w=460)
    d.action("n2", D, 200, "Изменить безопасный лимит в карточке пациента",
             [A("TC-ACL-03 только лимит"), A("TC-CON-05 сквозной: 35 мин")], w=460)
    d.action("n3", P, 400, "Через 1,5 с после последнего изменения запросить синхронизацию",
             [B("D-08 было: раз в 5 мин")])
    d.action("n4", S, 420, "Сохранить лимит, проверить 10–240, обновить updated_at",
             [A("TC-ACL-04 лимит 5 → 422"), A("TC-LIM-06")], w=470)
    d.action("n5", P, 620, "Синхронизация профиля (после правки, при открытии приложения на любой вкладке, по расписанию)",
             [B("D-01 была только на «Сегодня»"), M("TC-LIM-03…05")], w=500)
    d.decision("d1", P, 880, "Есть сеть?", [T("TC-SYN-06, 07")], bside="right")
    d.decision("d2", P, 1080, "Правка на телефоне позже серверной?", [T("TC-LIM-07 конфликт офлайн")],
               bside="left", w=360, h=130)
    d.action("n6", S, 1095, "Принять лимит с телефона, обновить updated_at", [A("TC-LIM-06")], w=470)
    d.action("n7", P, 1320, "Принять лимит и профиль с сервера",
             [A("D-09: ProfileFieldsTest ×5"), M("D-09 на телефоне")])
    d.action("n8", P, 1540, "Показать «Совпадает с сервером: N мин»; напоминания используют новый лимит",
             [M("TC-LIM-01 подпись"), A("Т3 ReminderPolicy: лимит из профиля")], w=500)
    d.end("e", P, 1780)
    d.edge("s.b", "n1.t")
    d.edge("s2.b", "n2.t")
    d.edge("n1.r", ("x", "n3.cx"), "n3.t")
    d.edge("n2.l", ("x", "n4.cx"), "n4.t")
    d.edge("n3.b", "n5.t")
    d.edge("n4.b", ("y", "n5.cy"), "n5.r", label="[ближайшая синхронизация]", lpos=("n5.r", 640 + 40))
    d.edge("n5.b", "d1.t")
    d.edge("d1.l", ("x", d.lx[1] + 26), ("y", "n5.cy"), "n5.l", label="[нет: правка ждёт в очереди]",
           lpos=(d.lx[1] - 250, 880 + 50))
    d.edge("d1.b", "d2.t", label="[да]")
    d.edge("d2.r", "n6.l", label="[да]")
    d.edge("d2.b", "n7.t", label="[нет]")
    d.edge("n7.b", "n8.t")
    d.edge("n6.b", ("y", "n8.cy"), "n8.r")
    d.edge("n8.b", "e.t")
    d.render(OUT / "Д3_Деятельность_UC-03_Изменение_лимита.svg")


def uc04():
    d = Activity("UC-04. Связь клиент ↔ специалист — как работает и чем проверено",
                 [("Тренер или врач", 600), ("Сервер", 620), ("Пользователь", 600)], 2000,
                 top_note="по рис. 5 ФС; тест Т7 (TC-CON-…)")
    Sp, S, U = 0, 1, 2
    d.start("s", Sp, 100)
    d.action("n1", Sp, 180, "На вкладке «Клиенты» / «Пациенты» ввести email пользователя и отправить запрос",
             [T("TC-CON-09, TC-UC-05 в приложении")], w=500)
    d.decision("d1", S, 400, "Email существует и это пользователь (не специалист)?", w=380, h=150,
               badges=[A("TC-CON-06: 404, 400")], bside="left")
    d.action("n2", Sp, 420, "Получить отказ: связь возможна только с пользователем", w=440, dx=30)
    d.end("e1", Sp, 436, dx=-262)
    d.decision("d2", S, 650, "Запрос или связь уже есть?", [A("TC-CON-02 повтор → 409")], bside="left")
    d.action("n3", Sp, 660, "Получить ошибку «Запрос уже отправлен или связь активна»", w=440, dx=30)
    d.end("e2", Sp, 676, dx=-262)
    d.action("n4", S, 860, "Создать связь со статусом pending; данные пользователя пока закрыты",
             [A("TC-CON-01 test_connection_lifecycle"), A("TC-CON-06 пользователь сам не создаёт")], w=520)
    d.action("n5", U, 1060, "Увидеть запрос в «Настройки → Мои специалисты»",
             [A("TC-CON-07 видит только свои"), T("TC-CON-09 на телефоне")], w=500)
    d.decision("d3", U, 1280, "Принять запрос?", [A("TC-CON-02 специалист сам не активирует")], bside="left")
    d.action("n6", S, 1295, "Перевести связь в active: профиль, сессии, журнал, статистика открыты",
             [A("TC-CON-03"), A("TC-ACL-01, 11, 13, 14"), A("TC-SYN-05 через POST + Override")], w=520)
    d.action("n7", Sp, 1520, "Открыть карточку пользователя: профиль, статистика, журнал",
             [A("TC-ACL-02 тренер без мед. данных"), A("TC-CON-05 сквозной")], w=500)
    d.action("n8", S, 1560, "Перевести связь в revoked: данные снова недоступны",
             [A("TC-CON-04 разрыв и повторное приглашение"), A("TC-CON-08 вернуть может только админ")], w=520)
    d.end("e3", Sp, 1780)
    d.end("e4", S, 1840)
    d.edge("s.b", "n1.t")
    d.edge("n1.r", ("x", "d1.cx"), "d1.t")
    d.edge("d1.l", "n2.r", label="[нет]")
    d.edge("n2.l", "e1.r")
    d.edge("d1.b", "d2.t", label="[да]")
    d.edge("d2.l", "n3.r", label="[да]")
    d.edge("n3.l", "e2.r")
    d.edge("d2.b", "n4.t", label="[нет]")
    d.edge("n4.r", ("x", "n5.cx"), "n5.t")
    d.edge("n5.b", "d3.t")
    d.edge("d3.l", "n6.r", label="[«Принять»]")
    d.edge("n6.l", ("x", "n7.cx"), "n7.t")
    d.edge("d3.b", ("y", "n8.cy"), "n8.r", label="[«Отклонить»]", lpos=("d3.cx", 1500))
    d.edge("n7.b", "e3.t")
    d.edge("n8.b", "e4.t")
    d.render(OUT / "Д4_Деятельность_UC-04_Связь_со_специалистом.svg")


def uc05_06():
    d = Activity("UC-05 и UC-06. Комплексы тренера и администрирование — как работает и чем проверено",
                 [("Тренер / администратор", 600), ("Сервер", 640), ("Приложение подопечного", 600)], 2050,
                 top_note="по рис. 6–7 ФС; тесты Т5, Т6")
    Tr, S, U = 0, 1, 2
    d.start("s", Tr, 100)
    d.decision("d1", Tr, 180, "Что создаёт тренер?")
    d.action("n1", S, 180, "Сохранить шаблон без назначения", [A("TC-ACL-09 шаблон")], w=460)
    d.action("n2", U, 180, "Шаблон виден только подопечным этого тренера", [A("TC-ACL-09 user2 не видит")], w=480)
    d.action("n3", Tr, 400, "Открыть карточку подопечного, ввести название и по порядку выбрать упражнения",
             [T("TC-UC-05 в приложении")], w=500)
    d.decision("d2", S, 580, "Подопечный тренера (связь active)?", [A("TC-ACL-09 чужой → 403")],
               bside="left", w=360, h=130)
    d.action("n4", Tr, 620, "Получить отказ сервера (403)", w=420, dx=40)
    d.action("n5", S, 800, "Создать комплекс type = coach_assigned; порядок упражнений сохраняется",
             [A("TC-ACL-09 [3, 1, 3]"), A("TC-ACL-08 пользователь и врач — 403")], w=520)
    d.action("n6", U, 990, "Загрузить комплекс при синхронизации и предлагать его первым в напоминаниях",
             [A("TC-ACL-07"), A("fullClientScenario: выбор комплекса")], w=500)
    # UC-06
    d.action("n7", Tr, 1180, "Администратор: вкладка «Упражнения» — добавить или удалить упражнение",
             [M("TC-UC-06 вход в /admin/")], w=500)
    d.decision("d3", S, 1300, "Упражнение входит в комплексы?", [A("TC-ACL-06 → 409")], bside="left",
               w=360, h=130)
    d.action("n8", S, 1500, "Сохранить изменения справочника (только admin)", [A("TC-ACL-05 test_exercises_table")],
             w=480)
    d.action("n9", Tr, 1640, "Вкладка «Комплексы»: системный комплекс; «Пользователи»: роль, блокировка, удаление",
             [A("TC-ACL-10 системный"), A("TC-ACC-09 роль, удаление")], w=500)
    d.action("n10", S, 1830, "Снять is_active: вход и любые запросы отклоняются (403)",
             [A("TC-ACC-07, TC-UC-07 test_blocked_user…")], w=500)
    d.end("e", S, 1990)
    d.end("e0", U, 330)
    d.end("e1", Tr, 624, dx=-262)
    d.edge("s.b", "d1.t")
    d.edge("d1.r", "n1.l", label="[шаблон]")
    d.edge("n1.r", "n2.l")
    d.edge("n2.b", "e0.t")
    d.edge("d1.b", "n3.t", label="[персональный]")
    d.edge("n3.r", ("x", "d2.cx"), "d2.t")
    d.edge("d2.l", "n4.r", label="[нет]")
    d.edge("n4.l", "e1.r")
    d.edge("d2.b", "n5.t", label="[да]")
    d.edge("n5.r", ("x", "n6.cx"), "n6.t")
    d.start("s2", Tr, 1095)
    d.edge("s2.b", "n7.t")
    d.edge("n7.r", ("x", "d3.cx"), "d3.t")
    d.edge("d3.b", "n8.t", label="[нет]")
    d.edge("d3.l", ("x", d.lx[1] + 24), ("y", "n9.cy"), "n9.r", label="[да: отказ с пояснением]",
           lpos=(d.lx[1] + 34, 1560))
    d.edge("n8.b", ("y", "n9.cy"), "n9.r")
    d.edge("n9.b", ("y", "n10.cy"), "n10.l")
    d.edge("n10.b", "e.t")
    d.render(OUT / "Д5_Деятельность_UC-05_06_Комплексы_и_администрирование.svg")


def monitor_cycle():
    """Как одно окно датчиков проходит через классы ядра — и какой тест проверяет каждый шаг."""
    d = Activity("Цикл MonitorService: одно окно датчиков (10 с) через классы ядра",
                 [("Датчики телефона", 480), ("Ядро клиента (core) — модульные тесты Т1–Т4", 760),
                  ("Офлайн-очередь и сервер", 560)], 1650, top_note="рис. 10 ФС в динамике")
    Sn, Co, Sv = 0, 1, 2
    d.start("s", Sn, 100)
    d.action("n1", Sn, 170, "Акселерометр, гироскоп, шагомер присылают замеры", w=400)
    d.action("n2", Co, 160, "SensorWindowBuilder.build(): СКО ускорения, гравитация, гироскоп, шаги",
             [A("TC-DET-08 builderComputesFeatures")], w=560)
    d.action("n3", Co, 340, "SitDetector.classify() → SITTING / STANDING / WALKING / ON_TABLE / UNKNOWN",
             [A("TC-DET-01…04 классификация"), A("TC-DET-05 шаги"), A("TC-DET-06 мало данных"),
              A("TC-DET-07 тряска")], w=600)
    d.action("n4", Co, 560, "SittingTracker.onWindow(): +10 с сидения; BreakTaken / SessionLost",
             [A("TC-TRK-01…04 накопление"), A("TC-TRK-05…08 перерыв"), T("TC-TRK-09 на телефоне")], w=600)
    d.action("n5", Co, 780, "ReminderPolicy.decide() → REMIND, NOT_YET, PAUSED, OUTSIDE_SCHEDULE, SNOOZED, LIMIT_REACHED",
             [A("TC-REM-01, 02"), A("TC-REM-04…07"), T("TC-REM-03, TC-NFR-01")], w=600)
    d.action("n6", Co, 1000, "SessionRecorder: сессия completed / interrupted_by_break / ignored",
             [A("TC-SES-01…04")], w=600)
    d.action("n7", Co, 1160, "BreakJournal: реакция accepted / postponed / ignored",
             [A("TC-BRK-01…07")], w=600)
    d.action("n8", Sv, 1080, "SyncStore → SyncManager → ApiClient: пакеты по 100, без дублей",
             [A("TC-SYN-02, 05 fullClientScenario"), A("TC-SYN-01, 04 pytest"), T("TC-SYN-06, 07")], w=500)
    d.action("n9", Sn, 400, "Режим исследования: ручная метка «Сижу / Стою / Хожу» + CSV",
             [A("TC-DET-09 LabelAgreementTest"), T("TC-DET-10 калибровка")], w=400)
    d.action("n10", Co, 1340, "MonitorService связывает классы, показывает уведомления, работает в фоне",
             [M("установка TC-INS-01…06"), T("TC-NFR-03…05 батарея, оболочки")], w=600)
    d.end("e", Co, 1560)
    d.edge("s.b", "n1.t")
    d.edge("n1.r", "n2.l")
    d.edge("n2.b", "n3.t")
    d.edge("n3.l", "n9.r", label="поза")
    d.edge("n3.b", "n4.t")
    d.edge("n4.b", "n5.t")
    d.edge("n5.b", "n6.t")
    d.edge("n6.b", "n7.t")
    d.edge("n6.r", ("x", "n8.cx"), "n8.t", label="SessionRecord")
    d.edge("n7.r", "n8.l", label="BreakRecord")
    d.edge("n7.b", "n10.t")
    d.edge("n10.b", "e.t")
    d.edge("n10.l", ("x", d.lx[0] + 16), ("y", "n1.cy"), "n1.l", label="[следующее окно через 10 с]",
           lpos=(d.lx[0] + 26, 1330))
    d.render(OUT / "Д6_Деятельность_Цикл_обработки_окна_датчиков.svg")


# =============================================================================================
# Диаграммы классов
# =============================================================================================

def core_classes():
    cd = ClassDiagram("Классы ядра клиента и их тестовые классы (JUnit)", 3300, 1780,
                      note="по рис. 10 ФС; зелёные — тестовые классы, пунктир «проверяет»")
    W = 560
    xs = [30, 680, 1330, 1980, 2630]
    # тестовые классы сверху
    cd.cls("tSD", 355, 90, W, "SitDetectorTest", test=True, stereo="test, Т1",
           methods=["✔ classifiesBasicPostures  TC-DET-01…04", "✔ stepsAloneMeanWalking  TC-DET-05",
                    "✔ tooFewSamplesIsUnknown  TC-DET-06", "✔ strongShakingWithout…  TC-DET-07",
                    "✔ builderComputesFeatures  TC-DET-08"])
    cd.cls("tST", xs[2], 90, W, "SittingTrackerTest", test=True, stereo="test, Т2",
           methods=["✔ accumulatesSitting  TC-TRK-01", "✔ shortStandUpDoesNotReset  TC-TRK-02",
                    "✔ phoneOnTableCounts…  TC-TRK-03", "✔ shortGapBetween…  TC-TRK-04",
                    "✔ walkingThirtyStepsIsBreak  TC-TRK-05", "✔ longStandingIsBreak  TC-TRK-06",
                    "✔ longGapResetsWithoutBreak  TC-TRK-07", "✔ manualBreakResets  TC-TRK-08"])
    cd.cls("tRP", xs[3], 90, W, "ReminderPolicyTest", test=True, stereo="test, Т3",
           methods=["✔ remindsAfterLimit  TC-REM-01", "✔ repeatsWithGrowing…  TC-REM-02",
                    "✔ respectsSchedule  TC-REM-04", "✔ quietHoursWithinOneDay  TC-REM-05",
                    "✔ pausesDuringCallAndDnd  TC-REM-06", "✔ snoozeDelaysReminder  TC-REM-07"])
    cd.cls("tLA", xs[4], 90, W, "LabelAgreementTest", test=True, stereo="test, Т1",
           methods=["✔ countsMatchesAndErrors  TC-DET-09"])
    y2 = 470
    cd.cls("SWB", xs[0], y2, W, "SensorWindowBuilder", attrs=["- accel / gyro / steps накопители"],
           methods=["+ addAccel(x, y, z) / addGyro(…)", "+ addSteps(n)", "+ build(start, end): SensorWindow"])
    cd.cls("SD", xs[1], y2, W, "SitDetector", attrs=["- config: DetectorConfig (пороги ФС, табл. 14)"],
           methods=["+ classify(w: SensorWindow): Posture"])
    cd.cls("ST", xs[2], y2, W, "SittingTracker", attrs=["+ sittingSeconds: Long", "- pending steps / walking / upright"],
           methods=["+ onWindow(w, posture): TrackerEvent?", "+ manualBreak(): BreakTaken", "+ restore(seconds, lastEnd)"])
    cd.cls("RP", xs[3], y2, W, "ReminderPolicy", attrs=["+ remindersInSession: Int"],
           methods=["+ decide(settings, ctx): Decision", "+ onReminderShown(now)", "+ onSessionReset()"])
    cd.cls("LA", xs[4], y2, W, "LabelAgreement", attrs=["+ labeled, matched, falseSitting, missedSitting"],
           methods=["+ add(label, posture)", "+ accuracyPercent: Int"])
    cd.cls("MS", 980, 830, 900, "MonitorService", stereo="Android Service",
           attrs=["- builder, detector, tracker, policy, recorder, journal"],
           methods=["- processWindow() раз в 10 с", "- checkReminder(settings, now)", "- onBreak(event) / snooze(min)"],
           badges=[("man", "TC-INS-01…06 запуск"), ("todo", "TC-REM-03, TC-UC-03"), ("todo", "TC-NFR-01…05")],
           note="Склеивает классы ядра и Android API; автотестами не покрыт — проверяется на телефоне и в пилоте")
    y4 = 1230
    cd.cls("SR", xs[0], y4, W, "SessionRecorder", attrs=["+ startMillis, steps, reminded"],
           methods=["+ onWindow(w, counted, sitting)", "+ onReminder()", "+ finish(end, sec, break): SessionRecord?"])
    cd.cls("BJ", xs[1], y4, W, "BreakJournal", attrs=["+ pending: PendingBreak?"],
           methods=["+ onReminder(now, workoutId)", "+ onPostponed() / onAccepted(now)",
                    "+ onWorkoutFinished(now, id, sec)", "+ onSessionLost() / tick(now)"])
    cd.cls("PF", xs[2], y4, W, "ProfileFields", stereo="ui, SettingsScreen",
           methods=["+ mergeProfileField(current, base, incoming)", "+ sameNumber(a, b) / sameText(a, b)"])
    cd.cls("SM", xs[3], y4, W, "SyncManager + SyncStore", stereo="data",
           attrs=["+ очередь до 2000, пакеты по 100"],
           methods=["+ sync(context): Boolean", "+ requestSync(context, 1500 мс)", "+ chooseWorkout(list, rotation)"])
    cd.cls("AC", xs[4], y4, W, "ApiClient", stereo="net",
           attrs=["- baseUrl, token"], methods=["+ get / post / put / patch / delete", "PATCH → POST + X-HTTP-Method-Override"])
    y5 = 1560
    cd.cls("tSR", xs[0], y5, W, "SessionRecorderTest", test=True, stereo="test, Т4",
           methods=["✔ 4 теста  TC-SES-01…04"])
    cd.cls("tBJ", xs[1], y5, W, "BreakJournalTest", test=True, stereo="test, Т4",
           methods=["✔ 7 тестов  TC-BRK-01…07"])
    cd.cls("tPF", xs[2], y5, W, "ProfileFieldsTest", test=True, stereo="test, регрессия D-09",
           methods=["✔ 5 тестов: правка сохраняется,", "   сервер обновляет нетронутые поля"])
    cd.cls("tSI", xs[3] + 300, y5, W + 20, "ServerIntegrationTest", test=True, stereo="test, сквозной, живой сервер",
           methods=["✔ fullClientScenario  TC-UC-02, SYN-02, 05, CON-05", "✔ wrongPasswordGivesReadableError  TC-ACC-05"])
    # связи сервиса (владение)
    for t in ("SWB", "SD", "ST", "RP"):
        cd.link("MS.t", ("y", 790), ("x", f"{t}.b"), f"{t}.b", kind="own")
    for t in ("SR", "BJ", "SM"):
        cd.link("MS.b", ("y", 1195), ("x", f"{t}.t"), f"{t}.t", kind="own")
    cd.link("SM.r", "AC.l", kind="dep", label="«use»")
    # тесты → классы
    cd.link("tSD.b:0.25", ("y", 440), ("x", "SWB.t"), "SWB.t", kind="test")
    cd.link("tSD.b:0.75", ("y", 440), ("x", "SD.t"), "SD.t", kind="test", label="«проверяет»", lpos=(1000, 432))
    cd.link("tST.b", "ST.t", kind="test")
    cd.link("tRP.b", "RP.t", kind="test")
    cd.link("tLA.b", "LA.t", kind="test")
    cd.link("tSR.t", "SR.b", kind="test")
    cd.link("tBJ.t", "BJ.b", kind="test")
    cd.link("tPF.t", "PF.b", kind="test")
    cd.link("tSI.t:0.2", ("y", 1530), ("x", "SM.b"), "SM.b", kind="test")
    cd.link("tSI.t:0.8", ("y", 1530), ("x", "AC.b"), "AC.b", kind="test", label="«проверяет» + сервер :8765",
            lpos=(2640, 1522))
    cd.save(OUT / "Д7_Классы_ядра_клиента_и_тесты.svg", legend_y=1730,
            extra="Клиент: 31 тест ядра + 5 регрессии D-09 + 2 сквозных = 38")


def domain_classes():
    cd = ClassDiagram("Модель предметной области на сервере и тесты API (pytest)", 3000, 1340,
                      note="по рис. 9 ФС; значки — функции tests/test_access_matrix.py")
    W = 900
    X = [30, 1050, 2070]
    hU = cd.cls("U", X[1], 90, W, "User", stereo="entity",
                attrs=["+ email {unique}, role, firstName, lastName", "+ isActive = true, - passwordHash (bcrypt)"],
                methods=["+ register / login / block / changeRole", "+ canSee(owner): Boolean — активная связь"],
                badges=[("auto", "TC-ACC-01 register_and_login"), ("auto", "TC-ACC-02 admin нельзя"),
                        ("auto", "TC-ACC-03 дубль 409"), ("auto", "TC-ACC-04 401"),
                        ("auto", "TC-ACC-07 блокировка"), ("auto", "TC-ACC-08 пароль"),
                        ("auto", "TC-ACC-09, ACL-01 users_table"), ("auto", "TC-SYN-04 Method-Override")])
    cd.cls("P", X[0], 90, W, "UserProfile", stereo="entity",
           attrs=["+ birthDate, weightKg, heightCm", "+ sitLimitMinutes = 30 {10..240}",
                  "+ goals (видит тренер), medicalRestrictions (видит врач)", "+ updatedAt"],
           methods=["+ setSitLimit(minutes, author)", "+ viewFor(viewer): ProfileView"],
           badges=[("auto", "TC-ACL-02 тренер без мед. данных"), ("auto", "TC-ACL-03 врач — только лимит"),
                   ("auto", "TC-ACL-04 лимит 5 → 422"), ("auto", "TC-LIM-06 updated_at"),
                   ("auto", "D-09 ProfileFieldsTest (клиент)")])
    cd.cls("AS", X[2], 90, W, "ActivitySession", stereo="entity",
           attrs=["+ start, end, sittingMinutes, steps", "+ status: completed | interrupted_by_break | ignored",
                  "UNIQUE (user_id, start_time)"],
           methods=["+ duration(), isTooShort()"],
           badges=[("auto", "TC-ACL-11, SYN-01 sessions_table"), ("auto", "TC-ACL-12 конец < начала"),
                   ("auto", "TC-ACL-14 stats"), ("auto", "TC-SES-01…04 (клиент)")])
    y2 = 90 + hU + 170
    cd.cls("UC", X[0], y2, W, "UserConnection", stereo="entity",
           attrs=["+ status: pending | active | revoked", "+ createdAt; UNIQUE (user, specialist)"],
           methods=["+ accept() / reject() / revoke()", "+ isActive(): Boolean"],
           badges=[("auto", "TC-CON-01…04 lifecycle"), ("auto", "TC-CON-06…08 rules"),
                   ("auto", "TC-CON-05 сквозной"), ("todo", "TC-CON-09 в приложении")])
    cd.cls("W", X[1], y2, W, "Workout", stereo="entity",
           attrs=["+ title, type: system | coach_assigned, createdAt", "CHECK type = system ⇔ creator IS NULL"],
           methods=["+ addExercise(e, position) / assignTo(user)", "+ isAvailableTo(user): Boolean"],
           badges=[("auto", "TC-ACL-07 видимость"), ("auto", "TC-ACL-08 user, doctor 403"),
                   ("auto", "TC-ACL-09 тренер CRUD"), ("auto", "TC-ACL-10 системный")])
    cd.cls("BL", X[2], y2, W, "BreakLog", stereo="entity",
           attrs=["+ triggeredAt, response: accepted | postponed | ignored", "+ actualDurationSec [0..1]",
                  "UNIQUE (user_id, triggered_at)"],
           methods=["+ accept(sec) / postpone() / ignore()"],
           badges=[("auto", "TC-ACL-13 breaks_table"), ("auto", "TC-SYN-02 сквозной"),
                   ("auto", "TC-BRK-01…07 (клиент)")])
    y3 = y2 + 520
    cd.cls("G", X[0], y3, W, "WorkoutGenerator", stereo="service",
           methods=["+ generate(user, maxDifficulty, targetSec {30..900}): Workout"],
           badges=[("auto", "TC-ACL-10 generate_personal_workout: ≥ 120 с, сложность ≤ medium")])
    cd.cls("WE", X[1], y3, W, "WorkoutExercise", stereo="entity", attrs=["+ position {1..30}, повторы разрешены"],
           badges=[("auto", "TC-ACL-09 порядок [3, 1, 3]")])
    cd.cls("E", X[2], y3, W, "Exercise", stereo="entity",
           attrs=["+ title, description, durationSec, difficulty"], methods=["+ isUsedInWorkouts(): Boolean"],
           badges=[("auto", "TC-ACL-05 exercises_table"), ("auto", "TC-ACL-06 в комплексе → 409")])
    cd.link("P.r:0.2", ("x", "U.l"), "U.l:0.2", label="1 : 1", lpos=(X[0] + W + 40, 128))
    cd.link("U.r:0.2", "AS.l:0.2", label="сидит 1 : N")
    cd.link("U.b:0.2", ("y", y2 - 60), ("x", "UC.t"), "UC.t", label="клиент / специалист", lpos=(560, y2 - 70))
    cd.link("U.b:0.5", "W.t", label="автор / назначен")
    cd.link("U.b:0.8", ("y", y2 - 60), ("x", "BL.t"), "BL.t", label="реагирует 1 : N", lpos=(2200, y2 - 70))
    cd.link("W.r:0.3", ("x", "BL.l"), "BL.l:0.3", label="предложен", lpos=(X[1] + W + 14, y2 + 58))
    cd.link("W.b", "WE.t", label="состав 1..30")
    cd.link("WE.r:0.5", ("x", "E.l"), "E.l:0.3", label="N : 1", lpos=(X[1] + W + 40, y3 + 56))
    cd.link("G.r:0.4", ("x", X[1] - 40), ("y", "W.l:0.5"), "W.l:0.5", kind="dep", label="«create»",
            lpos=(X[1] - 140, y3 - 20))
    cd.save(OUT / "Д8_Классы_предметной_области_и_тесты_API.svg", legend_y=1290,
            extra="Сервер: 24 теста pytest, каждый на новой БД в памяти с демо-данными")


def access_matrix():
    """Матрица доступа (Концепция, табл. 18): какой тест проверяет каждую ячейку."""
    rows = [
        ("Users", [("R, U свои", "users_table, password_change"), ("R подопечные", "users_table"),
                   ("R пациенты", "users_table"), ("CRUD", "users_table, blocked_user")]),
        ("UserProfiles", [("CRUD свой", "profiles_table, register"), ("R подопечные, без мед.", "profiles_table"),
                          ("R, U* только лимит", "profiles_table, updated_at"), ("CRUD", "profiles_table")]),
        ("Exercises", [("R", "exercises_table"), ("R", "exercises_table"), ("– (403)", "exercises_table"),
                       ("CRUD", "exercises_table, exercise_in_use")]),
        ("Workouts", [("R системные и свои", "user_sees…, user_cannot_modify, generate"), ("CRUD свои", "coach_crud_own"),
                      ("– (403)", "doctor_has_no_workout"), ("CRUD", "admin_system_workouts")]),
        ("WorkoutExercises", [("R в доступных", "user_sees_system…"), ("CRUD в своих", "coach_crud_own (порядок)"),
                              ("– (403)", "doctor_has_no_workout"), ("CRUD", "admin_system, exercise_in_use")]),
        ("ActivitySessions", [("C, R свои", "sessions_table, time_validation"), ("R подопечные", "sessions_table, stats"),
                              ("R пациенты", "sessions_table"), ("CRUD", "sessions_table")]),
        ("BreaksLog", [("C, R свои", "breaks_table"), ("R подопечные", "breaks_table"),
                       ("R пациенты", "breaks_table"), ("CRUD", "breaks_table")]),
        ("UserConnections", [("R, U принять/отклонить", "connection_lifecycle, rules"),
                             ("C, R, U свои", "connection_rules, lifecycle"), ("C, R, U свои", "connection_lifecycle"),
                             ("CRUD", "connection_rules")]),
    ]
    roles = ["Пользователь", "Тренер", "Врач", "Администратор"]
    x0, y0, cw0, cw, rh, hh = 30, 110, 300, 560, 96, 60
    W = x0 * 2 + cw0 + cw * 4
    H = y0 + hh + rh * len(rows) + 150
    s = Svg(W, H)
    s.text(24, 44, "Матрица доступа «8 таблиц × 4 роли»: какой автотест проверяет каждую ячейку", fs=26,
           anchor="start", weight="bold")
    s.text(W - 24, 44, "Концепция, табл. 18; test_access_matrix.py — 32 ячейки, все покрыты, включая запреты", fs=15,
           anchor="end", fill=C["muted"])
    s.rect(x0, y0, cw0, hh, C["lane_head"], C["stroke"])
    s.text(x0 + cw0 / 2, y0 + 37, "Таблица", fs=19, weight="bold")
    for i, r in enumerate(roles):
        s.rect(x0 + cw0 + i * cw, y0, cw, hh, C["lane_head"], C["stroke"])
        s.text(x0 + cw0 + i * cw + cw / 2, y0 + 37, r, fs=19, weight="bold")
    for j, (table, cells) in enumerate(rows):
        y = y0 + hh + j * rh
        s.rect(x0, y, cw0, rh, "#ffffff", C["stroke"])
        s.text(x0 + 16, y + rh / 2 + 7, table, fs=19, anchor="start", weight="bold")
        for i, (rights, tests) in enumerate(cells):
            x = x0 + cw0 + i * cw
            deny = rights.startswith("–")
            s.rect(x, y, cw, rh, "#f6f8fb" if deny else C["auto_fill"], C["stroke"])
            s.text(x + 16, y + 34, rights, fs=18, anchor="start", weight="bold",
                   fill=C["guard"] if deny else C["text"])
            s.text(x + 16, y + 68, "✔ " + tests, fs=15, anchor="start", fill=C["auto_text"])
    yb = y0 + hh + rh * len(rows) + 30
    s.text(x0, yb, "* Врач меняет только max_sitting_limit_minutes; изменение другого поля → 403 (test_profiles_table).",
           fs=16, anchor="start", fill=C["muted"])
    s.text(x0, yb + 28, "Специалист видит данные только при связи active: pending и revoked → 403 "
           "(test_users_table, test_connection_lifecycle). Имена тестов — без префикса test_.",
           fs=16, anchor="start", fill=C["muted"])
    legend(s, 20, H - 50)
    s.save(OUT / "Д9_Матрица_доступа_и_тесты_API.svg")


def overview():
    """Какие наборы тестов на какие части системы смотрят."""
    W, H = 2600, 960
    s = Svg(W, H)
    s.text(24, 44, "Обзор: 62 автотеста и что каждый набор проверяет", fs=26, anchor="start", weight="bold")
    s.text(W - 24, 44, "./run_tests.sh — все наборы одной командой", fs=15, anchor="end", fill=C["muted"])

    def box(x, y, w, h, title, lines, test=False, fill=None):
        s.rect(x, y, w, h, fill or (C["test_body"] if test else "#ffffff"),
               C["auto_stroke"] if test else C["stroke"], sw=2.5, rx=14)
        s.rect(x, y, w, 46, C["test_head"] if test else C["lane_head"], C["auto_stroke"] if test else C["stroke"],
               sw=2.5, rx=14)
        s.text(x + w / 2, y + 31, title, fs=19, weight="bold")
        ty = y + 76
        for ln in lines:
            for part in wrap(ln, w - 32, 16):
                s.text(x + 16, ty, part, fs=16, anchor="start")
                ty += 23

    def arrow(pts, label=None, lx=None, ly=None):
        s.line(pts, color=C["auto_stroke"], dash="7,5", open_arrow=True)
        if label:
            s.text(lx, ly, label, fs=15, anchor="start", fill=C["auto_text"], italic=True)

    TY, TH, SY, SH = 90, 190, 430, 240
    box(40, TY, 560, TH, "JUnit: ядро клиента — 31", [
        "Т1 поза: 6 · Т2 счётчик: 8 · Т3 напоминания: 6 · Т4 сессии и журнал: 11",
        "синтетические окна датчиков, без Android · диаграммы Д6, Д7"], test=True)
    box(640, TY, 520, TH, "JUnit: регрессия D-09 — 5", [
        "ProfileFieldsTest: поля «Настроек» принимают значения с сервера и не теряют правку пользователя · Д3, Д7"],
        test=True)
    box(1200, TY, 600, TH, "JUnit: сквозные — 2", [
        "ServerIntegrationTest против живого сервера с демо-данными: регистрация, очередь без дублей, связь с врачом, "
        "лимит 35, 403 без связи, текст ошибки входа · Д1, Д4, Д7"], test=True)
    box(1840, TY, 720, TH, "pytest: REST API — 24", [
        "Т5 учётки · Т6 матрица доступа 8 × 4 · Т7 связи · Т8 Method-Override и дубли · Т9 updated_at",
        "TestClient + SQLite в памяти, демо-данные · Д8, Д9"], test=True)
    box(40, SY, 760, SH, "Android-клиент", [
        "core/: SensorWindowBuilder, SitDetector, SittingTracker, ReminderPolicy, SessionRecorder, BreakJournal, LabelAgreement",
        "ui/: экраны Compose, ProfileFields · data/, net/: SyncStore, SyncManager, ApiClient",
        "service/: MonitorService, уведомления — вручную на телефоне"])
    box(920, SY, 760, SH, "Сервер FastAPI /api/v1", [
        "routers: users, workouts (+ генератор), activity (сессии, журнал, статистика), connections",
        "access.py: роль + активная связь на каждом запросе · security.py: bcrypt, JWT, блокировка",
        "X-HTTP-Method-Override для клиентов без PATCH"])
    box(1800, SY, 760, SH, "База данных", [
        "8 таблиц: Users, UserProfiles, Exercises, Workouts, WorkoutExercises, ActivitySessions, BreaksLog, UserConnections",
        "UNIQUE против дублей офлайн-очереди, CHECK-ограничения",
        "в тестах API — SQLite в памяти; на стенде — PostgreSQL 16"])
    s.line([(800, SY + 150), (920, SY + 150)])
    s.text(812, SY + 138, "REST, JSON", fs=14, anchor="start", fill=C["muted"], italic=True)
    s.line([(1680, SY + 150), (1800, SY + 150)])
    b = TY + TH
    arrow([(320, b), (320, SY)], "core/", 332, b + 80)
    arrow([(900, b), (900, 340), (600, 340), (600, SY)], "ui/ProfileFields", 612, 332)
    arrow([(1250, b), (1250, 385), (760, 385), (760, SY)], "core + net", 772, 377)
    arrow([(1350, b), (1350, SY)], "живой сервер :8765", 1362, b + 80)
    arrow([(2200, b), (2200, SY)], "БД в памяти", 2212, b + 80)
    arrow([(2000, b), (2000, 350), (1560, 350), (1560, SY)], "все роуты API", 1572, 342)
    box(40, 720, 2520, 150, "Ручные проверки (не автотесты) — по отчёту о тестировании", [
        "Выполнено 17: вход на телефоне, лимит телефон ⇄ сервер (TC-LIM-01…05), дубли на PostgreSQL, веб-панель, "
        "развёртывание и установка (TC-INS-01…06), регрессия D-09 на телефоне.",
        "Запланировано 14: реальное сидение и напоминание (TC-TRK-09, TC-REM-03, TC-UC-03), без сети (TC-SYN-06, 07, "
        "TC-LIM-07), кабинет тренера (TC-CON-09, TC-UC-05), точность и пилот (TC-DET-10, TC-NFR-01…05)."],
        fill="#f7f9fc")
    legend(s, 20, H - 50)
    s.save(OUT / "Д0_Обзор_наборов_тестов.svg")


def to_png():
    try:
        import cairosvg
    except ImportError:
        print("cairosvg не установлен — PNG не построены (SVG открываются в браузере)")
        return
    for f in sorted(OUT.glob("*.svg")):
        cairosvg.svg2png(url=str(f), write_to=str(f.with_suffix(".png")), output_width=None, scale=1.0)


if __name__ == "__main__":
    only = sys.argv[1:]
    for fn in (overview, monitor_cycle, uc01, uc02, uc03, uc04, uc05_06, core_classes, domain_classes, access_matrix):
        if not only or fn.__name__ in only:
            fn()
    to_png()
    print("Готово:", ", ".join(sorted(p.name for p in OUT.glob("*.svg"))))
