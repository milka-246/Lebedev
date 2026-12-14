"""Автотесты матрицы доступа (Концепция, табл. 18): 8 таблиц × 4 роли, включая запреты."""

from datetime import datetime, timedelta, timezone

from .conftest import login


def _iso(dt: datetime) -> str:
    return dt.astimezone(timezone.utc).isoformat()


# --- Аутентификация -----------------------------------------------------------------


def test_register_and_login(client):
    r = client.post(
        "/api/v1/auth/register",
        json={"email": "New@Example.com", "password": "secret1", "first_name": "Новый"},
    )
    assert r.status_code == 201
    assert r.json()["user"]["role"] == "user"
    api = login(client, "new@example.com", "secret1")
    # Профиль создаётся автоматически с лимитом по умолчанию 30 минут.
    assert api.get(f"/users/{api.id}/profile").json()["max_sitting_limit_minutes"] == 30


def test_cannot_self_register_admin(client):
    r = client.post("/api/v1/auth/register", json={"email": "x@x.ru", "password": "secret1", "role": "admin"})
    assert r.status_code == 403


def test_duplicate_email(client):
    r = client.post("/api/v1/auth/register", json={"email": "user@warmup.local", "password": "secret1"})
    assert r.status_code == 409


def test_wrong_password_and_no_token(client):
    assert client.post("/api/v1/auth/login", json={"email": "user@warmup.local", "password": "bad"}).status_code == 401
    assert client.get("/api/v1/users/me").status_code == 401
    assert client.get("/api/v1/users/me", headers={"Authorization": "Bearer junk"}).status_code == 401


def test_blocked_user_cannot_work(client, admin, user):
    assert admin.patch(f"/users/{user.id}", {"is_active": False}).status_code == 200
    assert user.get("/users/me").status_code == 403
    r = client.post("/api/v1/auth/login", json={"email": "user@warmup.local", "password": "demo123"})
    assert r.status_code == 403


# --- Users ---------------------------------------------------------------------------


def test_users_table(user, user2, coach, doctor, admin):
    # Пользователь: R, U своих данных
    assert user.get("/users/me").status_code == 200
    assert user.patch("/users/me", {"first_name": "Петя"}).json()["first_name"] == "Петя"
    assert user.get(f"/users/{user2.id}").status_code == 403
    assert user.get("/users").status_code == 403
    # Тренер и врач: R подопечных / пациентов
    assert coach.get(f"/users/{user.id}").status_code == 200
    assert coach.get(f"/users/{user2.id}").status_code == 403  # связь pending
    assert doctor.get(f"/users/{user.id}").status_code == 200
    assert doctor.get(f"/users/{user2.id}").status_code == 403
    assert coach.patch(f"/users/{user.id}", {"first_name": "X"}).status_code == 403
    # Админ: CRUD
    assert len(admin.get("/users").json()) == 5
    r = admin.post("/users", {"email": "c2@x.ru", "password": "secret1", "role": "coach"})
    assert r.status_code == 201
    assert admin.patch(f"/users/{r.json()['id']}", {"role": "doctor"}).json()["role"] == "doctor"
    assert admin.delete(f"/users/{r.json()['id']}").status_code == 204


def test_password_change(client, user):
    assert user.patch("/users/me", {"password": "newpass1"}).status_code == 200
    login(client, "user@warmup.local", "newpass1")


# --- UserProfiles -----------------------------------------------------------------------


def test_profiles_table(user, user2, coach, doctor, admin):
    # Пользователь: CRUD своего профиля
    r = user.put(f"/users/{user.id}/profile", {"weight_kg": 80, "max_sitting_limit_minutes": 50})
    assert r.status_code == 200 and r.json()["weight_kg"] == 80
    assert user.get(f"/users/{user2.id}/profile").status_code == 403
    assert user.put(f"/users/{user2.id}/profile", {"weight_kg": 1}).status_code == 403
    # Тренер: только чтение подопечных
    coach_view = coach.get(f"/users/{user.id}/profile").json()
    assert coach_view["goals"] and coach_view["medical_restrictions"] is None  # CR-001
    assert coach.put(f"/users/{user.id}/profile", {"max_sitting_limit_minutes": 30}).status_code == 403
    assert coach.get(f"/users/{user2.id}/profile").status_code == 403
    # Врач: читает пациента и меняет только лимит
    assert doctor.get(f"/users/{user.id}/profile").json()["medical_restrictions"]
    r = doctor.put(f"/users/{user.id}/profile", {"max_sitting_limit_minutes": 35})
    assert r.status_code == 200 and r.json()["max_sitting_limit_minutes"] == 35
    assert doctor.put(f"/users/{user.id}/profile", {"weight_kg": 70}).status_code == 403
    assert doctor.put(f"/users/{user2.id}/profile", {"max_sitting_limit_minutes": 35}).status_code == 403
    # Лимит вне допустимого диапазона отклоняется
    assert user.put(f"/users/{user.id}/profile", {"max_sitting_limit_minutes": 5}).status_code == 422
    # Удаление: владелец и админ
    assert coach.delete(f"/users/{user.id}/profile").status_code == 403
    assert user2.delete(f"/users/{user2.id}/profile").status_code == 204
    assert admin.put(f"/users/{user2.id}/profile", {"height_cm": 170}).status_code == 200


# --- Exercises ------------------------------------------------------------------------


def test_exercises_table(user, coach, doctor, admin):
    assert len(user.get("/exercises").json()) > 5
    assert coach.get("/exercises").status_code == 200
    assert doctor.get("/exercises").status_code == 403
    body = {"title": "Новое", "description": "", "duration_sec": 30, "difficulty_level": "easy"}
    for api in (user, coach, doctor):
        assert api.post("/exercises", body).status_code == 403
    ex = admin.post("/exercises", body).json()
    assert admin.put(f"/exercises/{ex['id']}", {**body, "title": "Изм."}).json()["title"] == "Изм."
    assert coach.delete(f"/exercises/{ex['id']}").status_code == 403
    assert admin.delete(f"/exercises/{ex['id']}").status_code == 204


def test_exercise_in_use_cannot_be_deleted(admin):
    assert admin.delete("/exercises/1").status_code == 409


# --- Workouts и WorkoutExercises ----------------------------------------------------------


def test_user_sees_system_and_assigned_workouts(user, user2):
    titles = {w["title"] for w in user.get("/workouts").json()}
    assert "Офисная разминка для шеи и плеч" in titles
    assert "Спина без скручиваний (от тренера)" in titles
    titles2 = {w["title"] for w in user2.get("/workouts").json()}
    assert "Спина без скручиваний (от тренера)" not in titles2


def test_user_cannot_modify_workouts(user):
    body = {"title": "Мой", "exercise_ids": [1]}
    assert user.post("/workouts", body).status_code == 403
    assert user.put("/workouts/1", body).status_code == 403
    assert user.delete("/workouts/1").status_code == 403


def test_doctor_has_no_workout_access(doctor):
    assert doctor.get("/workouts").status_code == 403


def test_coach_crud_own_workouts(coach, user, user2, ids):
    # Персональная тренировка подопечному
    w = coach.post("/workouts", {"title": "Для Петра", "assigned_to_user_id": user.id, "exercise_ids": [3, 1, 3]})
    assert w.status_code == 201
    w = w.json()
    assert w["type"] == "coach_assigned" and w["creator_id"] == coach.id
    assert [i["exercise"]["id"] for i in w["items"]] == [3, 1, 3]  # порядок сохраняется
    assert w["total_duration_sec"] == 20 + 30 + 20
    assert any(x["id"] == w["id"] for x in user.get("/workouts").json())
    # Назначить не-подопечному нельзя
    assert coach.post("/workouts", {"title": "X", "assigned_to_user_id": user2.id, "exercise_ids": [1]}).status_code == 403
    # Шаблон без назначения видят подопечные
    t = coach.post("/workouts", {"title": "Шаблон", "exercise_ids": [2]}).json()
    assert any(x["id"] == t["id"] for x in user.get("/workouts").json())
    assert not any(x["id"] == t["id"] for x in user2.get("/workouts").json())
    # Изменение и удаление своих
    r = coach.put(f"/workouts/{w['id']}", {"title": "Новое имя", "assigned_to_user_id": user.id, "exercise_ids": [5]})
    assert r.json()["title"] == "Новое имя" and len(r.json()["items"]) == 1
    assert coach.delete(f"/workouts/{t['id']}").status_code == 204
    # Тренер видит только свои комплексы; системные менять не может
    assert all(x["creator_id"] == coach.id for x in coach.get("/workouts").json())
    assert coach.put("/workouts/1", {"title": "X", "exercise_ids": [1]}).status_code == 403
    assert coach.delete("/workouts/1").status_code == 403


def test_admin_system_workouts(admin, user):
    w = admin.post("/workouts", {"title": "Системный", "exercise_ids": [1, 2]}).json()
    assert w["type"] == "system" and w["creator_id"] is None
    assert any(x["id"] == w["id"] for x in user.get("/workouts").json())
    assert admin.delete(f"/workouts/{w['id']}").status_code == 204


def test_generate_personal_workout(user, coach):
    r = user.post("/workouts/generate", {"difficulty": "medium", "target_duration_sec": 120})
    assert r.status_code == 201
    w = r.json()
    assert w["type"] == "system" and w["creator_id"] is None and w["assigned_to_user_id"] == user.id
    assert w["total_duration_sec"] >= 120
    assert all(i["exercise"]["difficulty_level"] in ("easy", "medium") for i in w["items"])
    assert coach.post("/workouts/generate", {}).status_code == 403


# --- ActivitySessions и BreaksLog ------------------------------------------------------------


def _session(start: datetime, minutes=50, status="interrupted_by_break"):
    return {
        "start_time": _iso(start),
        "end_time": _iso(start + timedelta(minutes=minutes)),
        "sitting_duration_minutes": minutes,
        "steps_count": 120,
        "status": status,
    }


def test_sessions_table(user, user2, coach, doctor, admin):
    t = datetime.now(timezone.utc).replace(microsecond=0) - timedelta(hours=2)
    r = user.post("/activity-sessions", [_session(t), _session(t + timedelta(hours=1), 20, "completed")])
    assert r.json() == {"created": 2, "skipped_duplicates": 0}
    # Повтор из офлайн-очереди не дублируется
    assert user.post("/activity-sessions", [_session(t)]).json() == {"created": 0, "skipped_duplicates": 1}
    mine = user.get("/activity-sessions").json()
    assert len(mine) > 2
    assert user.get(f"/activity-sessions?user_id={user2.id}").status_code == 403
    # Специалисты читают подопечных, но не создают
    assert coach.get(f"/activity-sessions?user_id={user.id}").status_code == 200
    assert doctor.get(f"/activity-sessions?user_id={user.id}").status_code == 200
    assert coach.get(f"/activity-sessions?user_id={user2.id}").status_code == 403
    assert coach.post("/activity-sessions", [_session(t)]).status_code == 403
    assert doctor.post("/activity-sessions", [_session(t)]).status_code == 403
    # Изменять и удалять — только админ
    sid = mine[-1]["id"]
    assert user.delete(f"/activity-sessions/{sid}").status_code == 403
    assert admin.put(f"/activity-sessions/{sid}", _session(t + timedelta(hours=1), 10, "ignored")).json()["status"] == "ignored"
    assert admin.delete(f"/activity-sessions/{sid}").status_code == 204


def test_session_time_validation(user):
    t = datetime.now(timezone.utc)
    bad = _session(t)
    bad["end_time"] = _iso(t - timedelta(minutes=1))
    assert user.post("/activity-sessions", [bad]).status_code == 422


def test_breaks_table(user, user2, coach, doctor, admin):
    t = datetime.now(timezone.utc).replace(microsecond=0)
    body = [
        {"workout_id": 1, "triggered_at": _iso(t), "response_status": "accepted", "actual_duration_sec": 140},
        {"workout_id": 99999, "triggered_at": _iso(t + timedelta(minutes=10)), "response_status": "postponed"},
    ]
    assert user.post("/breaks", body).json()["created"] == 2
    saved = user.get("/breaks").json()
    assert saved[-1]["workout_id"] is None  # несуществующий комплекс обнуляется
    assert coach.get(f"/breaks?user_id={user.id}").status_code == 200
    assert doctor.get(f"/breaks?user_id={user.id}").status_code == 200
    assert doctor.get(f"/breaks?user_id={user2.id}").status_code == 403
    assert coach.post("/breaks", body).status_code == 403
    assert user.delete(f"/breaks/{saved[-1]['id']}").status_code == 403
    assert admin.delete(f"/breaks/{saved[-1]['id']}").status_code == 204


def test_stats(user, user2, coach):
    s = user.get(f"/users/{user.id}/stats?days=7").json()
    assert len(s["days"]) == 7
    assert sum(d["sitting_minutes"] for d in s["days"]) > 0  # демо-история
    assert coach.get(f"/users/{user.id}/stats").status_code == 200
    assert coach.get(f"/users/{user2.id}/stats").status_code == 403


# --- UserConnections --------------------------------------------------------------------------


def test_connection_lifecycle(client, user2, doctor, coach):
    # Врач приглашает по email → pending, данных пока не видно
    c = doctor.post("/connections", {"email": "user2@warmup.local"})
    assert c.status_code == 201 and c.json()["status"] == "pending"
    cid = c.json()["id"]
    assert doctor.get(f"/users/{user2.id}/profile").status_code == 403
    # Повторный запрос — конфликт
    assert doctor.post("/connections", {"email": "user2@warmup.local"}).status_code == 409
    # Врач не может сам активировать связь
    assert doctor.patch(f"/connections/{cid}", {"status": "active"}).status_code == 403
    # Пользователь подтверждает
    assert user2.patch(f"/connections/{cid}", {"status": "active"}).json()["status"] == "active"
    assert doctor.get(f"/users/{user2.id}/profile").status_code == 200
    # Посторонний специалист не видит чужую связь
    assert coach.patch(f"/connections/{cid}", {"status": "revoked"}).status_code == 404
    # Разрыв связи закрывает доступ
    assert doctor.patch(f"/connections/{cid}", {"status": "revoked"}).status_code == 200
    assert doctor.get(f"/users/{user2.id}/profile").status_code == 403
    # После отзыва можно пригласить снова
    assert doctor.post("/connections", {"user_id": user2.id}).json()["status"] == "pending"


def test_connection_rules(user, user2, coach, doctor, admin):
    assert user.post("/connections", {"email": "coach@warmup.local"}).status_code == 403
    assert coach.post("/connections", {"email": "doctor@warmup.local"}).status_code == 400  # только с user
    assert coach.post("/connections", {"email": "nobody@x.ru"}).status_code == 404
    assert coach.post("/connections", {"user_id": user2.id, "status": "active"}).status_code == 403
    # Каждый видит только свои связи
    mine = user.get("/connections").json()
    assert {c["specialist"]["role"] for c in mine} == {"coach", "doctor"}
    assert all(c["specialist"]["id"] == coach.id for c in coach.get("/connections").json())
    # Пользователь отклоняет pending
    pending = [c for c in user2.get("/connections").json() if c["status"] == "pending"][0]
    assert user2.patch(f"/connections/{pending['id']}", {"status": "revoked"}).status_code == 200
    # Вернуть revoked → active может только админ
    assert user2.patch(f"/connections/{pending['id']}", {"status": "active"}).status_code == 403
    assert admin.patch(f"/connections/{pending['id']}", {"status": "active"}).status_code == 200
    # Админ: CRUD
    assert len(admin.get("/connections").json()) == 3
    r = admin.post("/connections", {"user_id": user2.id, "specialist_id": doctor.id})
    assert r.status_code == 201 and r.json()["status"] == "active"
    assert admin.delete(f"/connections/{r.json()['id']}").status_code == 204
    assert user.delete(f"/connections/{mine[0]['id']}").status_code == 403


def test_method_override_for_patch(client, user):
    r = client.post(
        "/api/v1/users/me",
        json={"first_name": "Через POST"},
        headers={**user.headers, "X-HTTP-Method-Override": "PATCH"},
    )
    assert r.status_code == 200 and r.json()["first_name"] == "Через POST"


def test_profile_updated_at_moves_on_limit_change(user, doctor):
    """Клиент сравнивает время своего изменения с updated_at: каждая смена лимита должна его сдвигать."""
    before = user.get(f"/users/{user.id}/profile").json()["updated_at"]
    saved = user.put(f"/users/{user.id}/profile", {"max_sitting_limit_minutes": 40}).json()
    assert saved["max_sitting_limit_minutes"] == 40 and saved["updated_at"] > before
    by_doctor = doctor.put(f"/users/{user.id}/profile", {"max_sitting_limit_minutes": 25}).json()
    assert by_doctor["updated_at"] > saved["updated_at"]
    assert user.get(f"/users/{user.id}/profile").json()["max_sitting_limit_minutes"] == 25
