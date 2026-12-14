"""Сессии сидения (ActivitySessions), журнал разминок (BreaksLog) и статистика."""

from datetime import date, datetime, timedelta, timezone

from fastapi import APIRouter, Depends, HTTPException, Query, Response, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from .. import schemas
from ..access import ensure_can_read_user_data
from ..db import get_db
from ..models import ActivitySession, BreakLog, BreakResponse, Role, User, Workout
from ..security import current_user, not_found, require_roles

router = APIRouter(tags=["activity"])


def _owner_id(actor: User, user_id: int | None) -> int:
    return actor.id if user_id is None else user_id


def _range(q, column, start: datetime | None, end: datetime | None):
    if start is not None:
        q = q.where(column >= start)
    if end is not None:
        q = q.where(column < end)
    return q


# --- Сессии сидения ------------------------------------------------------------


@router.post("/activity-sessions", response_model=schemas.BatchResult, status_code=201)
def create_sessions(
    items: list[schemas.SessionIn],
    actor: User = Depends(require_roles(Role.user, Role.admin)),
    db: Session = Depends(get_db),
):
    """Пакетная загрузка из офлайн-очереди клиента. Повтор (тот же start_time) пропускается."""
    existing = set(
        db.scalars(
            select(ActivitySession.start_time).where(
                ActivitySession.user_id == actor.id,
                ActivitySession.start_time.in_([i.start_time for i in items]),
            )
        )
    )
    existing = {t.replace(tzinfo=timezone.utc) if t.tzinfo is None else t for t in existing}
    created = 0
    seen: set[datetime] = set()
    for item in items:
        if item.end_time < item.start_time:
            raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "end_time раньше start_time")
        if item.start_time in existing or item.start_time in seen:
            continue
        seen.add(item.start_time)
        db.add(ActivitySession(user_id=actor.id, **item.model_dump()))
        created += 1
    db.commit()
    return schemas.BatchResult(created=created, skipped_duplicates=len(items) - created)


@router.get("/activity-sessions", response_model=list[schemas.SessionOut])
def list_sessions(
    user_id: int | None = None,
    start: datetime | None = Query(default=None, alias="from"),
    end: datetime | None = Query(default=None, alias="to"),
    actor: User = Depends(current_user),
    db: Session = Depends(get_db),
):
    owner = _owner_id(actor, user_id)
    ensure_can_read_user_data(db, actor, owner)
    q = select(ActivitySession).where(ActivitySession.user_id == owner).order_by(ActivitySession.start_time)
    return list(db.scalars(_range(q, ActivitySession.start_time, start, end)))


@router.put("/activity-sessions/{session_id}", response_model=schemas.SessionOut)
def update_session(
    session_id: int,
    data: schemas.SessionIn,
    _: User = Depends(require_roles(Role.admin)),
    db: Session = Depends(get_db),
):
    s = db.get(ActivitySession, session_id)
    if s is None:
        raise not_found("Сессия не найдена")
    for k, v in data.model_dump().items():
        setattr(s, k, v)
    db.commit()
    return s


@router.delete("/activity-sessions/{session_id}", status_code=204)
def delete_session(session_id: int, _: User = Depends(require_roles(Role.admin)), db: Session = Depends(get_db)):
    s = db.get(ActivitySession, session_id)
    if s is None:
        raise not_found("Сессия не найдена")
    db.delete(s)
    db.commit()
    return Response(status_code=204)


# --- Журнал разминок ------------------------------------------------------------


@router.post("/breaks", response_model=schemas.BatchResult, status_code=201)
def create_breaks(
    items: list[schemas.BreakIn],
    actor: User = Depends(require_roles(Role.user, Role.admin)),
    db: Session = Depends(get_db),
):
    existing = set(
        db.scalars(
            select(BreakLog.triggered_at).where(
                BreakLog.user_id == actor.id, BreakLog.triggered_at.in_([i.triggered_at for i in items])
            )
        )
    )
    existing = {t.replace(tzinfo=timezone.utc) if t.tzinfo is None else t for t in existing}
    workout_ids = {i.workout_id for i in items if i.workout_id is not None}
    known = set(db.scalars(select(Workout.id).where(Workout.id.in_(workout_ids)))) if workout_ids else set()
    created = 0
    seen: set[datetime] = set()
    for item in items:
        if item.triggered_at in existing or item.triggered_at in seen:
            continue
        seen.add(item.triggered_at)
        data = item.model_dump()
        if data["workout_id"] not in known:
            data["workout_id"] = None  # комплекс могли удалить, пока клиент был офлайн
        db.add(BreakLog(user_id=actor.id, **data))
        created += 1
    db.commit()
    return schemas.BatchResult(created=created, skipped_duplicates=len(items) - created)


@router.get("/breaks", response_model=list[schemas.BreakOut])
def list_breaks(
    user_id: int | None = None,
    start: datetime | None = Query(default=None, alias="from"),
    end: datetime | None = Query(default=None, alias="to"),
    actor: User = Depends(current_user),
    db: Session = Depends(get_db),
):
    owner = _owner_id(actor, user_id)
    ensure_can_read_user_data(db, actor, owner)
    q = select(BreakLog).where(BreakLog.user_id == owner).order_by(BreakLog.triggered_at)
    return list(db.scalars(_range(q, BreakLog.triggered_at, start, end)))


@router.put("/breaks/{break_id}", response_model=schemas.BreakOut)
def update_break(
    break_id: int, data: schemas.BreakIn, _: User = Depends(require_roles(Role.admin)), db: Session = Depends(get_db)
):
    b = db.get(BreakLog, break_id)
    if b is None:
        raise not_found("Запись не найдена")
    for k, v in data.model_dump().items():
        setattr(b, k, v)
    db.commit()
    return b


@router.delete("/breaks/{break_id}", status_code=204)
def delete_break(break_id: int, _: User = Depends(require_roles(Role.admin)), db: Session = Depends(get_db)):
    b = db.get(BreakLog, break_id)
    if b is None:
        raise not_found("Запись не найдена")
    db.delete(b)
    db.commit()
    return Response(status_code=204)


# --- Статистика -------------------------------------------------------------------


def _aware(t: datetime) -> datetime:
    return t.replace(tzinfo=timezone.utc) if t.tzinfo is None else t


@router.get("/users/{user_id}/stats", response_model=schemas.StatsOut)
def stats(
    user_id: int,
    days: int = Query(default=7, ge=1, le=90),
    tz_offset_minutes: int = Query(default=180, ge=-720, le=840, description="Смещение часового пояса клиента"),
    actor: User = Depends(current_user),
    db: Session = Depends(get_db),
):
    """Агрегаты по дням для экрана «Сегодня» и кабинетов тренера и врача."""
    ensure_can_read_user_data(db, actor, user_id)
    tz = timezone(timedelta(minutes=tz_offset_minutes))
    today = datetime.now(tz).date()
    first = today - timedelta(days=days - 1)
    since = datetime.combine(first, datetime.min.time(), tz)

    buckets: dict[date, schemas.DayStats] = {
        first + timedelta(days=i): schemas.DayStats(
            date=first + timedelta(days=i),
            sitting_minutes=0,
            sessions=0,
            longest_session_minutes=0,
            steps=0,
            reminders=0,
            accepted=0,
            postponed=0,
            ignored=0,
            exercise_seconds=0,
        )
        for i in range(days)
    }
    sessions = db.scalars(
        select(ActivitySession).where(ActivitySession.user_id == user_id, ActivitySession.start_time >= since)
    )
    for s in sessions:
        d = buckets.get(_aware(s.start_time).astimezone(tz).date())
        if d is None:
            continue
        d.sitting_minutes += s.sitting_duration_minutes
        d.sessions += 1
        d.longest_session_minutes = max(d.longest_session_minutes, s.sitting_duration_minutes)
        d.steps += s.steps_count
    breaks = db.scalars(select(BreakLog).where(BreakLog.user_id == user_id, BreakLog.triggered_at >= since))
    for b in breaks:
        d = buckets.get(_aware(b.triggered_at).astimezone(tz).date())
        if d is None:
            continue
        d.reminders += 1
        if b.response_status == BreakResponse.accepted:
            d.accepted += 1
        elif b.response_status == BreakResponse.postponed:
            d.postponed += 1
        else:
            d.ignored += 1
        d.exercise_seconds += b.actual_duration_sec or 0
    return schemas.StatsOut(user_id=user_id, days=sorted(buckets.values(), key=lambda x: x.date, reverse=True))
