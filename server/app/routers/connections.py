"""Связи клиент ↔ специалист (UserConnections).

Запрос создаёт специалист в статусе pending, пользователь переводит его в active
или revoked (CR-004). Любая сторона может разорвать активную связь.
"""

from fastapi import APIRouter, Depends, HTTPException, Response, status
from sqlalchemy import select
from sqlalchemy.orm import Session, joinedload

from .. import schemas
from ..db import get_db
from ..models import ConnectionStatus, Role, User, UserConnection, utcnow
from ..security import current_user, forbidden, not_found, require_roles

router = APIRouter(tags=["connections"])

_SPECIALISTS = (Role.coach, Role.doctor)


def _query():
    return select(UserConnection).options(
        joinedload(UserConnection.user), joinedload(UserConnection.specialist)
    )


@router.get("/connections", response_model=list[schemas.ConnectionOut])
def list_connections(
    status_filter: ConnectionStatus | None = None,
    actor: User = Depends(current_user),
    db: Session = Depends(get_db),
):
    q = _query().order_by(UserConnection.id)
    if actor.role == Role.user:
        q = q.where(UserConnection.user_id == actor.id)
    elif actor.role in _SPECIALISTS:
        q = q.where(UserConnection.specialist_id == actor.id)
    if status_filter is not None:
        q = q.where(UserConnection.status == status_filter)
    return list(db.scalars(q))


@router.post("/connections", response_model=schemas.ConnectionOut, status_code=201)
def create_connection(
    data: schemas.ConnectionIn,
    actor: User = Depends(require_roles(Role.coach, Role.doctor, Role.admin)),
    db: Session = Depends(get_db),
):
    if data.user_id is not None:
        target = db.get(User, data.user_id)
    elif data.email is not None:
        target = db.scalar(select(User).where(User.email == data.email.lower()))
    else:
        raise HTTPException(status.HTTP_400_BAD_REQUEST, "Укажите email или user_id")
    if target is None or not target.is_active:
        raise not_found("Пользователь не найден")
    if target.role != Role.user:
        raise HTTPException(status.HTTP_400_BAD_REQUEST, "Связь возможна только с обычным пользователем")

    if actor.role == Role.admin:
        specialist = db.get(User, data.specialist_id) if data.specialist_id else None
        if specialist is None or specialist.role not in _SPECIALISTS:
            raise HTTPException(status.HTTP_400_BAD_REQUEST, "Укажите specialist_id тренера или врача")
        new_status = data.status or ConnectionStatus.active
    else:
        if data.specialist_id not in (None, actor.id) or data.status is not None:
            raise forbidden("Специалист создаёт только свои запросы в статусе pending")
        specialist = actor
        new_status = ConnectionStatus.pending

    conn = db.scalar(
        select(UserConnection).where(
            UserConnection.user_id == target.id, UserConnection.specialist_id == specialist.id
        )
    )
    if conn is not None and conn.status != ConnectionStatus.revoked and actor.role != Role.admin:
        raise HTTPException(status.HTTP_409_CONFLICT, "Запрос уже отправлен или связь активна")
    if conn is None:
        conn = UserConnection(user_id=target.id, specialist_id=specialist.id, status=new_status)
        db.add(conn)
    else:
        conn.status = new_status
        conn.created_at = utcnow()
    db.commit()
    return db.scalar(_query().where(UserConnection.id == conn.id))


# Какие переходы разрешены каждой стороне: (из статуса, в статус).
_USER_MOVES = {
    (ConnectionStatus.pending, ConnectionStatus.active),
    (ConnectionStatus.pending, ConnectionStatus.revoked),
    (ConnectionStatus.active, ConnectionStatus.revoked),
}
_SPECIALIST_MOVES = {
    (ConnectionStatus.pending, ConnectionStatus.revoked),
    (ConnectionStatus.active, ConnectionStatus.revoked),
}


@router.patch("/connections/{connection_id}", response_model=schemas.ConnectionOut)
def update_connection(
    connection_id: int,
    data: schemas.ConnectionUpdate,
    actor: User = Depends(current_user),
    db: Session = Depends(get_db),
):
    conn = db.scalar(_query().where(UserConnection.id == connection_id))
    if conn is None:
        raise not_found("Связь не найдена")
    move = (conn.status, data.status)
    if actor.role == Role.admin:
        allowed = True
    elif actor.id == conn.user_id:
        allowed = move in _USER_MOVES
    elif actor.id == conn.specialist_id:
        allowed = move in _SPECIALIST_MOVES
    else:
        raise not_found("Связь не найдена")
    if not allowed:
        raise forbidden(f"Нельзя перевести связь из {conn.status.value} в {data.status.value}")
    conn.status = data.status
    db.commit()
    return conn


@router.delete("/connections/{connection_id}", status_code=204)
def delete_connection(
    connection_id: int, _: User = Depends(require_roles(Role.admin)), db: Session = Depends(get_db)
):
    conn = db.get(UserConnection, connection_id)
    if conn is None:
        raise not_found("Связь не найдена")
    db.delete(conn)
    db.commit()
    return Response(status_code=204)
