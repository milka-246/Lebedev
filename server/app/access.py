"""Проверки доступа по связям (Концепция, раздел 5.4).

«Подопечные / пациенты» — пользователи, связанные со специалистом записью
UserConnections в статусе active.
"""

from sqlalchemy import select
from sqlalchemy.orm import Session

from .models import ConnectionStatus, Role, User, UserConnection
from .security import forbidden


def has_active_connection(db: Session, specialist_id: int, user_id: int) -> bool:
    return (
        db.scalar(
            select(UserConnection.id).where(
                UserConnection.specialist_id == specialist_id,
                UserConnection.user_id == user_id,
                UserConnection.status == ConnectionStatus.active,
            )
        )
        is not None
    )


def can_read_user_data(db: Session, actor: User, owner_id: int) -> bool:
    """Чтение Users, UserProfiles, ActivitySessions, BreaksLog конкретного пользователя."""
    if actor.role == Role.admin or actor.id == owner_id:
        return True
    if actor.role in (Role.coach, Role.doctor):
        return has_active_connection(db, actor.id, owner_id)
    return False


def ensure_can_read_user_data(db: Session, actor: User, owner_id: int) -> None:
    if not can_read_user_data(db, actor, owner_id):
        raise forbidden("Нет доступа к данным этого пользователя")


def active_client_ids(db: Session, specialist_id: int) -> list[int]:
    return list(
        db.scalars(
            select(UserConnection.user_id).where(
                UserConnection.specialist_id == specialist_id,
                UserConnection.status == ConnectionStatus.active,
            )
        )
    )


def active_specialist_ids(db: Session, user_id: int, role: Role | None = None) -> list[int]:
    q = (
        select(UserConnection.specialist_id)
        .join(User, User.id == UserConnection.specialist_id)
        .where(UserConnection.user_id == user_id, UserConnection.status == ConnectionStatus.active)
    )
    if role is not None:
        q = q.where(User.role == role)
    return list(db.scalars(q))
