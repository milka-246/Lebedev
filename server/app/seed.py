"""Демо-данные: справочник упражнений, системные комплексы и учётные записи всех ролей.

Пароли ниже — тестовые значения для локального стенда и защиты, не для продакшена.
"""

import random
from datetime import datetime, timedelta, timezone

from sqlalchemy import select
from sqlalchemy.orm import Session

from .models import (
    ActivitySession,
    BreakLog,
    BreakResponse,
    ConnectionStatus,
    Difficulty,
    Exercise,
    Role,
    SessionStatus,
    User,
    UserConnection,
    UserProfile,
    Workout,
    WorkoutExercise,
    WorkoutType,
)
from .security import hash_password

DEMO_PASSWORD = "demo123"
DEMO_USERS = [
    # email, роль, имя, фамилия
    ("admin@warmup.local", Role.admin, "Анна", "Админова"),
    ("coach@warmup.local", Role.coach, "Иван", "Тренеров"),
    ("doctor@warmup.local", Role.doctor, "Ольга", "Врачева"),
    ("user@warmup.local", Role.user, "Пётр", "Сидоров"),
    ("user2@warmup.local", Role.user, "Мария", "Офисная"),
]

EXERCISES = [
    ("Наклоны головы", "Медленно наклоняйте голову к правому и левому плечу, затем вперёд. Без рывков.", 30, Difficulty.easy),
    ("Вращение плечами", "Плавно вращайте плечами назад 10 раз, затем вперёд 10 раз.", 30, Difficulty.easy),
    ("Потягивание вверх", "Встаньте, сцепите пальцы в замок и тянитесь руками вверх, вставая на носки.", 20, Difficulty.easy),
    ("Наклоны в стороны", "Стоя, руки на поясе. Наклоняйтесь поочерёдно вправо и влево.", 30, Difficulty.easy),
    ("Ходьба на месте", "Шагайте на месте, высоко поднимая колени и работая руками.", 60, Difficulty.easy),
    ("Растяжка запястий", "Вытяните руку ладонью вперёд, второй рукой мягко потяните пальцы на себя.", 30, Difficulty.easy),
    ("Перекаты с пятки на носок", "Стоя, медленно перекатывайтесь с пяток на носки, разгружая икры.", 30, Difficulty.easy),
    ("Приседания", "Ноги на ширине плеч, спина прямая. 10–15 медленных приседаний.", 45, Difficulty.medium),
    ("Выпады на месте", "Поочерёдные выпады вперёд, колено не выходит за носок.", 45, Difficulty.medium),
    ("Скручивания стоя", "Руки перед грудью, разворачивайте корпус вправо и влево, таз неподвижен.", 30, Difficulty.medium),
    ("Отжимания от стола", "Упритесь руками в край стола, 10–12 отжиманий с прямой спиной.", 40, Difficulty.medium),
    ("Планка у стены", "Упритесь предплечьями в стену под углом, держите корпус прямым.", 40, Difficulty.medium),
    ("Прыжки «звёздочка»", "Прыжки с разведением рук и ног в стороны. Только если позволяет обстановка.", 45, Difficulty.hard),
    ("Берпи без прыжка", "Присед, упор лёжа, возврат в присед, подъём. 6–8 повторов.", 60, Difficulty.hard),
]

SYSTEM_WORKOUTS = [
    ("Офисная разминка для шеи и плеч", ["Наклоны головы", "Вращение плечами", "Растяжка запястий", "Потягивание вверх"]),
    ("Быстрый перерыв на ногах", ["Ходьба на месте", "Перекаты с пятки на носок", "Наклоны в стороны"]),
    ("Разминка для спины", ["Потягивание вверх", "Скручивания стоя", "Наклоны в стороны", "Приседания"]),
]


def seed_demo(db: Session) -> bool:
    """Заполняет пустую БД. Возвращает False, если данные уже есть."""
    if db.scalar(select(User.id).limit(1)) is not None:
        return False

    exercises = {}
    for title, desc, dur, diff in EXERCISES:
        ex = Exercise(title=title, description=desc, duration_sec=dur, difficulty_level=diff)
        db.add(ex)
        exercises[title] = ex
    db.flush()

    for title, names in SYSTEM_WORKOUTS:
        w = Workout(title=title, type=WorkoutType.system)
        w.items = [WorkoutExercise(position=i, exercise_id=exercises[n].id) for i, n in enumerate(names, 1)]
        db.add(w)

    users = {}
    pw = hash_password(DEMO_PASSWORD)
    for email, role, first, last in DEMO_USERS:
        u = User(email=email, password_hash=pw, role=role, first_name=first, last_name=last)
        db.add(u)
        users[email] = u
    db.flush()

    client = users["user@warmup.local"]
    client2 = users["user2@warmup.local"]
    coach = users["coach@warmup.local"]
    doctor = users["doctor@warmup.local"]
    db.add(
        UserProfile(
            user_id=client.id,
            weight_kg=82,
            height_cm=180,
            max_sitting_limit_minutes=30,
            goals="Убрать боль в пояснице, больше двигаться в течение дня",
            medical_restrictions="Протрузия L4–L5: без резких скручиваний",
        )
    )
    db.add(UserProfile(user_id=client2.id, max_sitting_limit_minutes=60))
    db.add_all(
        [
            UserConnection(user_id=client.id, specialist_id=coach.id, status=ConnectionStatus.active),
            UserConnection(user_id=client.id, specialist_id=doctor.id, status=ConnectionStatus.active),
            UserConnection(user_id=client2.id, specialist_id=coach.id, status=ConnectionStatus.pending),
        ]
    )

    personal = Workout(
        title="Спина без скручиваний (от тренера)",
        type=WorkoutType.coach_assigned,
        creator_id=coach.id,
        assigned_to_user_id=client.id,
    )
    personal.items = [
        WorkoutExercise(position=i, exercise_id=exercises[n].id)
        for i, n in enumerate(["Потягивание вверх", "Наклоны в стороны", "Перекаты с пятки на носок", "Ходьба на месте"], 1)
    ]
    db.add(personal)
    db.flush()

    _demo_activity(db, client.id, personal.id)
    db.commit()
    return True


def _demo_activity(db: Session, user_id: int, workout_id: int) -> None:
    """Неделя истории, чтобы экраны статистики не были пустыми."""
    rnd = random.Random(42)
    now = datetime.now(timezone.utc).replace(second=0, microsecond=0)
    for day in range(6, 0, -1):
        t = (now - timedelta(days=day)).replace(hour=6, minute=0)  # 09:00 по Москве
        for _ in range(rnd.randint(4, 7)):
            minutes = rnd.randint(20, 75)
            reminded = minutes >= 30
            status = rnd.choice([SessionStatus.interrupted_by_break, SessionStatus.ignored]) if reminded else SessionStatus.completed
            end = t + timedelta(minutes=minutes)
            db.add(
                ActivitySession(
                    user_id=user_id,
                    start_time=t,
                    end_time=end,
                    sitting_duration_minutes=minutes,
                    steps_count=rnd.randint(30, 400),
                    status=status,
                )
            )
            if reminded:
                response = {
                    SessionStatus.interrupted_by_break: BreakResponse.accepted,
                    SessionStatus.ignored: rnd.choice([BreakResponse.ignored, BreakResponse.postponed]),
                }[status]
                db.add(
                    BreakLog(
                        user_id=user_id,
                        workout_id=workout_id,
                        triggered_at=t + timedelta(minutes=30),
                        response_status=response,
                        actual_duration_sec=rnd.randint(90, 180) if response == BreakResponse.accepted else None,
                    )
                )
            t = end + timedelta(minutes=rnd.randint(5, 20))
