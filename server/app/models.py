"""Модель данных WarmUp Time (Концепция, раздел 5) с принятыми запросами CR-001…CR-004."""

import enum
from datetime import date, datetime, timezone

from sqlalchemy import (
    Boolean,
    CheckConstraint,
    Date,
    DateTime,
    Enum,
    Float,
    ForeignKey,
    Integer,
    String,
    Text,
    UniqueConstraint,
)
from sqlalchemy.orm import Mapped, mapped_column, relationship

from .db import Base


def utcnow() -> datetime:
    return datetime.now(timezone.utc)


def _enum(cls: type[enum.Enum], name: str) -> Enum:
    # В PostgreSQL создаётся настоящий ENUM-тип, в SQLite — VARCHAR с CHECK.
    return Enum(cls, name=name, values_callable=lambda e: [m.value for m in e], validate_strings=True)


class Role(str, enum.Enum):
    user = "user"
    coach = "coach"
    doctor = "doctor"
    admin = "admin"


class Difficulty(str, enum.Enum):
    easy = "easy"
    medium = "medium"
    hard = "hard"


class WorkoutType(str, enum.Enum):
    system = "system"
    coach_assigned = "coach_assigned"


class SessionStatus(str, enum.Enum):
    completed = "completed"
    interrupted_by_break = "interrupted_by_break"
    ignored = "ignored"


class BreakResponse(str, enum.Enum):
    accepted = "accepted"
    ignored = "ignored"
    postponed = "postponed"


class ConnectionStatus(str, enum.Enum):
    active = "active"
    pending = "pending"
    revoked = "revoked"


class User(Base):
    __tablename__ = "users"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    email: Mapped[str] = mapped_column(String(255), unique=True, index=True)
    password_hash: Mapped[str] = mapped_column(String(255))
    role: Mapped[Role] = mapped_column(_enum(Role, "user_role"), default=Role.user)
    first_name: Mapped[str] = mapped_column(String(100), default="")
    last_name: Mapped[str] = mapped_column(String(100), default="")
    # CR-002: блокировка учётной записи администратором.
    is_active: Mapped[bool] = mapped_column(Boolean, default=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)

    profile: Mapped["UserProfile | None"] = relationship(
        back_populates="user", cascade="all, delete-orphan", uselist=False
    )


class UserProfile(Base):
    __tablename__ = "user_profiles"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    # CR-004: связь 1 : 1.
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), unique=True)
    birth_date: Mapped[date | None] = mapped_column(Date)
    weight_kg: Mapped[float | None] = mapped_column(Float)
    height_cm: Mapped[float | None] = mapped_column(Float)
    max_sitting_limit_minutes: Mapped[int] = mapped_column(Integer, default=30)
    # CR-001: цели (видит тренер) и медицинские ограничения (видит врач).
    goals: Mapped[str | None] = mapped_column(Text)
    medical_restrictions: Mapped[str | None] = mapped_column(Text)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow, onupdate=utcnow)

    user: Mapped[User] = relationship(back_populates="profile")

    __table_args__ = (
        CheckConstraint("max_sitting_limit_minutes BETWEEN 10 AND 240", name="ck_profile_limit"),
    )


class Exercise(Base):
    __tablename__ = "exercises"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    title: Mapped[str] = mapped_column(String(200))
    description: Mapped[str] = mapped_column(Text, default="")
    duration_sec: Mapped[int] = mapped_column(Integer)
    difficulty_level: Mapped[Difficulty] = mapped_column(_enum(Difficulty, "difficulty_level"))

    __table_args__ = (CheckConstraint("duration_sec > 0", name="ck_exercise_duration"),)


class Workout(Base):
    __tablename__ = "workouts"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    creator_id: Mapped[int | None] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    assigned_to_user_id: Mapped[int | None] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    title: Mapped[str] = mapped_column(String(200))
    type: Mapped[WorkoutType] = mapped_column(_enum(WorkoutType, "workout_type"))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)

    items: Mapped[list["WorkoutExercise"]] = relationship(
        back_populates="workout", cascade="all, delete-orphan", order_by="WorkoutExercise.position"
    )

    __table_args__ = (
        # CR-004: type = 'system' тогда и только тогда, когда creator_id IS NULL.
        CheckConstraint(
            "(type = 'system' AND creator_id IS NULL) OR (type = 'coach_assigned' AND creator_id IS NOT NULL)",
            name="ck_workout_type_creator",
        ),
    )


class WorkoutExercise(Base):
    __tablename__ = "workout_exercises"

    workout_id: Mapped[int] = mapped_column(ForeignKey("workouts.id", ondelete="CASCADE"), primary_key=True)
    # CR-003: порядок упражнений в комплексе.
    position: Mapped[int] = mapped_column(Integer, primary_key=True)
    exercise_id: Mapped[int] = mapped_column(ForeignKey("exercises.id", ondelete="RESTRICT"))

    workout: Mapped[Workout] = relationship(back_populates="items")
    exercise: Mapped[Exercise] = relationship()


class ActivitySession(Base):
    __tablename__ = "activity_sessions"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    start_time: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    end_time: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    sitting_duration_minutes: Mapped[int] = mapped_column(Integer)
    steps_count: Mapped[int] = mapped_column(Integer, default=0)
    status: Mapped[SessionStatus] = mapped_column(_enum(SessionStatus, "session_status"))

    __table_args__ = (
        # Повторная отправка из офлайн-очереди не создаёт дубль.
        UniqueConstraint("user_id", "start_time", name="uq_session_user_start"),
        CheckConstraint("end_time >= start_time", name="ck_session_time"),
    )


class BreakLog(Base):
    __tablename__ = "breaks_log"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    workout_id: Mapped[int | None] = mapped_column(ForeignKey("workouts.id", ondelete="SET NULL"))
    triggered_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    response_status: Mapped[BreakResponse] = mapped_column(_enum(BreakResponse, "break_response"))
    actual_duration_sec: Mapped[int | None] = mapped_column(Integer)

    __table_args__ = (UniqueConstraint("user_id", "triggered_at", name="uq_break_user_triggered"),)


class UserConnection(Base):
    __tablename__ = "user_connections"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    specialist_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    status: Mapped[ConnectionStatus] = mapped_column(_enum(ConnectionStatus, "connection_status"))
    # CR-004: кто и когда отправил запрос.
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)

    user: Mapped[User] = relationship(foreign_keys=[user_id])
    specialist: Mapped[User] = relationship(foreign_keys=[specialist_id])

    __table_args__ = (
        UniqueConstraint("user_id", "specialist_id", name="uq_connection_pair"),
        CheckConstraint("user_id <> specialist_id", name="ck_connection_not_self"),
    )
