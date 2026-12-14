"""Единый справочник автотестов WarmUp Time.

Связывает каждый автотест с тестом документа «Спецификации и сценарии тестов» (Т1–Т12),
тестовыми случаями TC-…, проверяемым классом / методом API и тем, что именно проверяется.
Используется сводкой прогона (summary.py) и генератором диаграмм (make_diagrams.py),
поэтому цифры в отчёте и на диаграммах берутся из одного места.
"""

# (набор, класс/модуль, метод) -> (Т, TC, что проверяется)
ANDROID = {
    # --- Т1. Определение позы: SitDetector, SensorWindowBuilder, LabelAgreement
    ("SitDetectorTest", "classifiesBasicPostures"): ("Т1", "TC-DET-01…04",
        "окно датчиков → «сидит», «стоит», «ходит», «телефон лежит» по порогам ФС, табл. 14"),
    ("SitDetectorTest", "stepsAloneMeanWalking"): ("Т1", "TC-DET-05",
        "≥ 4 шагов за окно — это ходьба даже при слабой тряске"),
    ("SitDetectorTest", "tooFewSamplesIsUnknown"): ("Т1", "TC-DET-06",
        "меньше 10 замеров акселерометра → «непонятно», а не ложное «сидит»"),
    ("SitDetectorTest", "strongShakingWithoutStepsIsWalkingNotSitting"): ("Т1", "TC-DET-07",
        "сильная тряска без шагов (транспорт) считается движением, не сидением"),
    ("SitDetectorTest", "builderComputesFeatures"): ("Т1", "TC-DET-08",
        "SensorWindowBuilder верно считает среднее, СКО, гравитацию, гироскоп, шаги и сбрасывается"),
    ("LabelAgreementTest", "countsMatchesAndErrors"): ("Т1", "TC-DET-09",
        "метрика точности режима исследования: совпадения, ложное «сидит», пропуск сидения"),
    # --- Т2. Счёт непрерывного сидения: SittingTracker
    ("SittingTrackerTest", "accumulatesSitting"): ("Т2", "TC-TRK-01",
        "каждое сидячее окно добавляет 10 с к счётчику"),
    ("SittingTrackerTest", "shortStandUpDoesNotReset"): ("Т2", "TC-TRK-02",
        "встал на 1–2 окна без шагов — счётчик не сбрасывается"),
    ("SittingTrackerTest", "phoneOnTableCountsAsSittingByDefault"): ("Т2", "TC-TRK-03",
        "«телефон лежит» по умолчанию считается сидением"),
    ("SittingTrackerTest", "shortGapBetweenSittingIsBridged"): ("Т2", "TC-TRK-04",
        "пропуск данных до 2 мин между сидячими окнами засчитывается как сидение"),
    ("SittingTrackerTest", "walkingThirtyStepsIsBreak"): ("Т2", "TC-TRK-05",
        "30 шагов → BreakTaken, счётчик 0"),
    ("SittingTrackerTest", "longStandingIsBreak"): ("Т2", "TC-TRK-06",
        "180 с на ногах → BreakTaken"),
    ("SittingTrackerTest", "longGapResetsWithoutBreak"): ("Т2", "TC-TRK-07",
        "пропуск данных 30 мин → SessionLost, перерыв не засчитан"),
    ("SittingTrackerTest", "manualBreakResets"): ("Т2", "TC-TRK-08",
        "кнопка «Я встал» → BreakTaken(manual), счётчик 0"),
    # --- Т3. Напоминания: ReminderPolicy
    ("ReminderPolicyTest", "remindsAfterLimit"): ("Т3", "TC-REM-01",
        "до лимита NOT_YET, на лимите REMIND"),
    ("ReminderPolicyTest", "repeatsWithGrowingIntervalAndStops"): ("Т3", "TC-REM-02",
        "повторы через 10, 20, 30 мин, затем LIMIT_REACHED"),
    ("ReminderPolicyTest", "respectsSchedule"): ("Т3", "TC-REM-04",
        "неактивный день и тихие часы через полночь → OUTSIDE_SCHEDULE"),
    ("ReminderPolicyTest", "quietHoursWithinOneDay"): ("Т3", "TC-REM-05",
        "тихие часы внутри дня подавляют только свой интервал"),
    ("ReminderPolicyTest", "pausesDuringCallAndDnd"): ("Т3", "TC-REM-06",
        "звонок и «Не беспокоить» → PAUSED (если включено)"),
    ("ReminderPolicyTest", "snoozeDelaysReminder"): ("Т3", "TC-REM-07",
        "«Через 10 мин» → SNOOZED до конца отсрочки"),
    # --- Т4. Сессии и журнал реакций: SessionRecorder, BreakJournal
    ("SessionRecorderTest", "sessionWithoutReminderIsCompleted"): ("Т4", "TC-SES-01",
        "встал до напоминания → сессия completed, шаги учтены"),
    ("SessionRecorderTest", "breakAfterReminderIsInterrupted"): ("Т4", "TC-SES-02",
        "перерыв после напоминания → interrupted_by_break"),
    ("SessionRecorderTest", "lostAfterReminderIsIgnored"): ("Т4", "TC-SES-03",
        "после напоминания данные пропали → ignored"),
    ("SessionRecorderTest", "tooShortSessionIsDropped"): ("Т4", "TC-SES-04",
        "сессия короче 1 мин на сервер не идёт"),
    ("BreakJournalTest", "postponeClosesReminder"): ("Т4", "TC-BRK-01",
        "«Через 10 мин» → реакция postponed"),
    ("BreakJournalTest", "unansweredReminderIsIgnoredOnNextOne"): ("Т4", "TC-BRK-02",
        "без ответа до следующего напоминания → ignored"),
    ("BreakJournalTest", "acceptedThenWorkoutRecordsDuration"): ("Т4", "TC-BRK-03",
        "«Встаю» + разминка 120 с → accepted с длительностью и комплексом"),
    ("BreakJournalTest", "acceptedWithoutWorkoutClosesAfterTimeout"): ("Т4", "TC-BRK-04",
        "«Встаю» без разминки 15 мин → accepted без длительности"),
    ("BreakJournalTest", "workoutWithoutReminderIsSelfInitiated"): ("Т4", "TC-BRK-05",
        "разминка без напоминания тоже пишется как accepted"),
    ("BreakJournalTest", "breakWithoutReminderIsNotLogged"): ("Т4", "TC-BRK-06",
        "перерыв без напоминания в журнал не пишется"),
    ("BreakJournalTest", "sessionLostIgnoresReminder"): ("Т4", "TC-BRK-07",
        "напоминание и потеря данных → ignored"),
    # --- Регрессия D-09: поля профиля на экране «Настройки»
    ("ProfileFieldsTest", "untouchedFieldTakesServerValue"): ("Т9", "TC-LIM-08 (D-09)",
        "поле, которое пользователь не трогал, принимает значение с сервера"),
    ("ProfileFieldsTest", "userEditIsKept"): ("Т9", "TC-LIM-08 (D-09)",
        "начатая правка пользователя не затирается сервером"),
    ("ProfileFieldsTest", "savedValueIsNormalized"): ("Т9", "TC-LIM-08 (D-09)",
        "«80» и «80.0» — одно значение, поле не считается изменённым"),
    ("ProfileFieldsTest", "textFieldsIgnoreSurroundingSpaces"): ("Т9", "TC-LIM-08 (D-09)",
        "пробелы по краям текста не считаются правкой"),
    ("ProfileFieldsTest", "numberComparison"): ("Т9", "TC-LIM-08 (D-09)",
        "сравнение чисел с запятой и точкой, пустые значения"),
    # --- Сквозные тесты клиента с живым сервером
    ("ServerIntegrationTest", "fullClientScenario"): ("Т5, Т7, Т8, Т10",
        "TC-UC-02, TC-SYN-02, TC-SYN-05, TC-CON-05",
        "регистрация → комплексы → сессия и реакция из ядра → очередь без дублей → "
        "связь с врачом (POST + X-HTTP-Method-Override) → лимит врача 35 виден клиенту → тренеру без связи 403"),
    ("ServerIntegrationTest", "wrongPasswordGivesReadableError"): ("Т5", "TC-ACC-05",
        "неверный пароль → ApiException 401 «Неверный email или пароль»"),
}

SERVER = {
    # --- Т5. Учётные записи и аутентификация
    "test_register_and_login": ("Т5", "TC-ACC-01", "регистрация 201, профиль с лимитом 30, email без учёта регистра"),
    "test_cannot_self_register_admin": ("Т5", "TC-ACC-02", "зарегистрироваться администратором нельзя (403)"),
    "test_duplicate_email": ("Т5", "TC-ACC-03", "повторный email → 409"),
    "test_wrong_password_and_no_token": ("Т5", "TC-ACC-04", "неверный пароль, нет токена, мусорный токен → 401"),
    "test_blocked_user_cannot_work": ("Т5", "TC-ACC-07, TC-UC-07", "заблокированный: запросы и вход → 403"),
    "test_password_change": ("Т5", "TC-ACC-08", "смена пароля через PATCH /users/me, вход с новым"),
    "test_users_table": ("Т5, Т6", "TC-ACC-09, TC-ACL-01", "матрица Users: свои R/U, специалист — только активная связь, админ CRUD"),
    # --- Т6. Разграничение доступа
    "test_profiles_table": ("Т6", "TC-ACL-02…04", "матрица UserProfiles: тренер без мед. ограничений, врач меняет только лимит, лимит 5 → 422"),
    "test_exercises_table": ("Т6", "TC-ACL-05", "матрица Exercises: изменяет только админ, врач не читает"),
    "test_exercise_in_use_cannot_be_deleted": ("Т6", "TC-ACL-06", "упражнение из комплекса удалить нельзя (409)"),
    "test_user_sees_system_and_assigned_workouts": ("Т6", "TC-ACL-07", "пользователь видит системные и назначенные ему комплексы"),
    "test_user_cannot_modify_workouts": ("Т6", "TC-ACL-08", "пользователь не создаёт и не меняет комплексы (403)"),
    "test_doctor_has_no_workout_access": ("Т6", "TC-ACL-08", "у врача нет доступа к комплексам (CR-005)"),
    "test_coach_crud_own_workouts": ("Т6", "TC-ACL-09", "тренер: свои комплексы и шаблоны, порядок упражнений, чужой подопечный 403"),
    "test_admin_system_workouts": ("Т6", "TC-ACL-10", "админ создаёт системный комплекс (creator = NULL)"),
    "test_generate_personal_workout": ("Т6", "TC-ACL-10", "генератор: ≥ 120 с, сложность ≤ заданной, type = system"),
    "test_sessions_table": ("Т6, Т8", "TC-ACL-11, TC-SYN-01", "матрица ActivitySessions + повтор той же start_time не создаёт дубль"),
    "test_session_time_validation": ("Т6", "TC-ACL-12", "конец сессии раньше начала → 422"),
    "test_breaks_table": ("Т6", "TC-ACL-13", "матрица BreaksLog; несуществующий комплекс → workout_id = null"),
    "test_stats": ("Т6", "TC-ACL-14", "статистика по дням: свой, специалист со связью, чужой тренер 403"),
    # --- Т7. Связи
    "test_connection_lifecycle": ("Т7", "TC-CON-01…04", "pending → active → revoked → повторное приглашение"),
    "test_connection_rules": ("Т7", "TC-CON-06…08", "кто может создавать связи и менять статус, видимость списков"),
    # --- Т8, Т9. Синхронизация
    "test_method_override_for_patch": ("Т8", "TC-SYN-04", "POST + X-HTTP-Method-Override: PATCH работает (D-02)"),
    "test_profile_updated_at_moves_on_limit_change": ("Т9", "TC-LIM-06", "каждое изменение лимита сдвигает updated_at — основа правила «побеждает позднее»"),
}

T_TITLES = {
    "Т1": "Определение позы", "Т2": "Счёт непрерывного сидения", "Т3": "Напоминания",
    "Т4": "Сессии и журнал реакций", "Т5": "Учётные записи и аутентификация",
    "Т6": "Разграничение доступа", "Т7": "Связи клиент ↔ специалист",
    "Т8": "Офлайн-очередь и синхронизация", "Т9": "Синхронизация лимита (вкл. регрессию D-09)",
    "Т10": "Сценарии использования",
}

# Ручные проверки из «Тестирования и отчётов об ошибках» (табл. 4) и ещё не выполненные.
MANUAL_DONE = ["TC-ACC-06", "TC-SYN-03", "TC-LIM-01", "TC-LIM-02", "TC-LIM-03", "TC-LIM-04", "TC-LIM-05",
               "TC-UC-01", "TC-UC-04", "TC-UC-06", "TC-INS-01…06", "D-09 на телефоне"]
MANUAL_TODO = ["TC-DET-10", "TC-TRK-09", "TC-REM-03", "TC-UC-03", "TC-SYN-06", "TC-SYN-07", "TC-LIM-07",
               "TC-CON-09", "TC-UC-05", "TC-NFR-01…05"]
