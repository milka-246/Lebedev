"""Схемы запросов и ответов REST API."""

from datetime import date, datetime, timezone
from typing import Annotated

import re

from pydantic import AfterValidator, BaseModel, ConfigDict, Field, PlainSerializer

from .models import BreakResponse, ConnectionStatus, Difficulty, Role, SessionStatus, WorkoutType


def _to_utc(v: datetime) -> datetime:
    # SQLite возвращает «наивное» время, клиент может прислать время со смещением: всё приводим к UTC.
    return v.replace(tzinfo=timezone.utc) if v.tzinfo is None else v.astimezone(timezone.utc)


_EMAIL_RE = re.compile(r"^[^@\s]+@[^@\s]+\.[^@\s]+$")


def _email(v: str) -> str:
    # Своя проверка вместо EmailStr: тот отвергает служебные домены (.local), нужные для демо-стенда.
    v = v.strip().lower()
    if len(v) > 255 or not _EMAIL_RE.match(v):
        raise ValueError("Некорректный email")
    return v


EmailStr = Annotated[str, AfterValidator(_email)]

UtcDatetime = Annotated[
    datetime,
    AfterValidator(_to_utc),
    PlainSerializer(lambda v: _to_utc(v).isoformat().replace("+00:00", "Z"), return_type=str, when_used="json"),
]


class ORM(BaseModel):
    model_config = ConfigDict(from_attributes=True)


# --- Учётные записи ---------------------------------------------------------


class RegisterIn(BaseModel):
    email: EmailStr
    password: str = Field(min_length=6, max_length=128)
    first_name: str = Field(default="", max_length=100)
    last_name: str = Field(default="", max_length=100)
    # Администратора создаёт только администратор.
    role: Role = Role.user


class LoginIn(BaseModel):
    email: EmailStr
    password: str


class UserOut(ORM):
    id: int
    email: str
    role: Role
    first_name: str
    last_name: str
    is_active: bool
    created_at: UtcDatetime


class TokenOut(BaseModel):
    access_token: str
    token_type: str = "bearer"
    user: UserOut


class MeUpdate(BaseModel):
    first_name: str | None = Field(default=None, max_length=100)
    last_name: str | None = Field(default=None, max_length=100)
    password: str | None = Field(default=None, min_length=6, max_length=128)


class AdminUserCreate(RegisterIn):
    is_active: bool = True


class AdminUserUpdate(MeUpdate):
    email: EmailStr | None = None
    role: Role | None = None
    is_active: bool | None = None


# --- Профиль -----------------------------------------------------------------


class ProfileIn(BaseModel):
    birth_date: date | None = None
    weight_kg: float | None = Field(default=None, gt=0, lt=400)
    height_cm: float | None = Field(default=None, gt=0, lt=300)
    max_sitting_limit_minutes: int | None = Field(default=None, ge=10, le=240)
    goals: str | None = Field(default=None, max_length=2000)
    medical_restrictions: str | None = Field(default=None, max_length=2000)


class ProfileOut(ORM):
    user_id: int
    birth_date: date | None
    weight_kg: float | None
    height_cm: float | None
    max_sitting_limit_minutes: int
    goals: str | None
    medical_restrictions: str | None
    updated_at: UtcDatetime


# --- Упражнения и комплексы -----------------------------------------------------


class ExerciseIn(BaseModel):
    title: str = Field(min_length=1, max_length=200)
    description: str = ""
    duration_sec: int = Field(gt=0, le=1800)
    difficulty_level: Difficulty


class ExerciseOut(ORM):
    id: int
    title: str
    description: str
    duration_sec: int
    difficulty_level: Difficulty


class WorkoutIn(BaseModel):
    title: str = Field(min_length=1, max_length=200)
    assigned_to_user_id: int | None = None
    # Упражнения в порядке выполнения; одно упражнение может повторяться.
    exercise_ids: list[int] = Field(min_length=1, max_length=30)


class WorkoutItemOut(BaseModel):
    position: int
    exercise: ExerciseOut


class WorkoutOut(ORM):
    id: int
    creator_id: int | None
    assigned_to_user_id: int | None
    title: str
    type: WorkoutType
    created_at: UtcDatetime
    total_duration_sec: int
    items: list[WorkoutItemOut]


class GenerateIn(BaseModel):
    difficulty: Difficulty = Difficulty.easy
    target_duration_sec: int = Field(default=120, ge=30, le=900)


# --- Активность ----------------------------------------------------------------


class SessionIn(BaseModel):
    start_time: UtcDatetime
    end_time: UtcDatetime
    sitting_duration_minutes: int = Field(ge=0, le=24 * 60)
    steps_count: int = Field(default=0, ge=0)
    status: SessionStatus


class SessionOut(ORM):
    id: int
    user_id: int
    start_time: UtcDatetime
    end_time: UtcDatetime
    sitting_duration_minutes: int
    steps_count: int
    status: SessionStatus


class BreakIn(BaseModel):
    workout_id: int | None = None
    triggered_at: UtcDatetime
    response_status: BreakResponse
    actual_duration_sec: int | None = Field(default=None, ge=0, le=3600)


class BreakOut(ORM):
    id: int
    user_id: int
    workout_id: int | None
    triggered_at: UtcDatetime
    response_status: BreakResponse
    actual_duration_sec: int | None


class BatchResult(BaseModel):
    created: int
    skipped_duplicates: int


class DayStats(BaseModel):
    date: date
    sitting_minutes: int
    sessions: int
    longest_session_minutes: int
    steps: int
    reminders: int
    accepted: int
    postponed: int
    ignored: int
    exercise_seconds: int


class StatsOut(BaseModel):
    user_id: int
    days: list[DayStats]


# --- Связи -------------------------------------------------------------------


class ConnectionIn(BaseModel):
    """Специалист приглашает пользователя по email или id. Админ дополнительно указывает специалиста и статус."""

    email: EmailStr | None = None
    user_id: int | None = None
    specialist_id: int | None = None
    status: ConnectionStatus | None = None


class ConnectionUpdate(BaseModel):
    status: ConnectionStatus


class UserBrief(ORM):
    id: int
    email: str
    role: Role
    first_name: str
    last_name: str


class ConnectionOut(ORM):
    id: int
    status: ConnectionStatus
    created_at: UtcDatetime
    user: UserBrief
    specialist: UserBrief
