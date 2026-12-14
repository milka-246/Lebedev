"""Справочник упражнений (Exercises), комплексы (Workouts) и их состав (WorkoutExercises)."""

from fastapi import APIRouter, Depends, HTTPException, Response, status
from sqlalchemy import or_, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session, selectinload

from .. import schemas
from ..access import active_client_ids, active_specialist_ids, has_active_connection
from ..db import get_db
from ..generator import generate_workout
from ..models import Exercise, Role, User, Workout, WorkoutExercise, WorkoutType
from ..security import current_user, forbidden, not_found, require_roles

router = APIRouter(tags=["workouts"])

_readers = require_roles(Role.user, Role.coach, Role.admin)


# --- Упражнения ------------------------------------------------------------------


@router.get("/exercises", response_model=list[schemas.ExerciseOut])
def list_exercises(_: User = Depends(_readers), db: Session = Depends(get_db)):
    return list(db.scalars(select(Exercise).order_by(Exercise.id)))


@router.get("/exercises/{exercise_id}", response_model=schemas.ExerciseOut)
def get_exercise(exercise_id: int, _: User = Depends(_readers), db: Session = Depends(get_db)):
    ex = db.get(Exercise, exercise_id)
    if ex is None:
        raise not_found("Упражнение не найдено")
    return ex


@router.post("/exercises", response_model=schemas.ExerciseOut, status_code=201)
def create_exercise(
    data: schemas.ExerciseIn, _: User = Depends(require_roles(Role.admin)), db: Session = Depends(get_db)
):
    ex = Exercise(**data.model_dump())
    db.add(ex)
    db.commit()
    return ex


@router.put("/exercises/{exercise_id}", response_model=schemas.ExerciseOut)
def update_exercise(
    exercise_id: int,
    data: schemas.ExerciseIn,
    _: User = Depends(require_roles(Role.admin)),
    db: Session = Depends(get_db),
):
    ex = db.get(Exercise, exercise_id)
    if ex is None:
        raise not_found("Упражнение не найдено")
    for k, v in data.model_dump().items():
        setattr(ex, k, v)
    db.commit()
    return ex


@router.delete("/exercises/{exercise_id}", status_code=204)
def delete_exercise(exercise_id: int, _: User = Depends(require_roles(Role.admin)), db: Session = Depends(get_db)):
    ex = db.get(Exercise, exercise_id)
    if ex is None:
        raise not_found("Упражнение не найдено")
    db.delete(ex)
    try:
        db.commit()
    except IntegrityError:
        db.rollback()
        raise HTTPException(status.HTTP_409_CONFLICT, "Упражнение входит в комплексы, сначала уберите его оттуда")
    return Response(status_code=204)


# --- Комплексы ---------------------------------------------------------------------


def workout_out(w: Workout) -> schemas.WorkoutOut:
    items = [schemas.WorkoutItemOut(position=i.position, exercise=i.exercise) for i in w.items]
    return schemas.WorkoutOut(
        id=w.id,
        creator_id=w.creator_id,
        assigned_to_user_id=w.assigned_to_user_id,
        title=w.title,
        type=w.type,
        created_at=w.created_at,
        total_duration_sec=sum(i.exercise.duration_sec for i in w.items),
        items=items,
    )


def _with_items():
    return selectinload(Workout.items).selectinload(WorkoutExercise.exercise)


def _visible_filter(db: Session, user: User):
    """Какие комплексы видит пользователь (Концепция, табл. 17)."""
    if user.role == Role.admin:
        return None
    if user.role == Role.coach:
        return Workout.creator_id == user.id
    coaches = active_specialist_ids(db, user.id, Role.coach)
    return or_(
        (Workout.type == WorkoutType.system) & Workout.assigned_to_user_id.is_(None),
        Workout.assigned_to_user_id == user.id,
        # Шаблоны тренера без назначения видят его подопечные с активной связью.
        Workout.creator_id.in_(coaches) & Workout.assigned_to_user_id.is_(None),
    )


def _load_visible(db: Session, user: User, workout_id: int) -> Workout:
    q = select(Workout).options(_with_items()).where(Workout.id == workout_id)
    flt = _visible_filter(db, user)
    if flt is not None:
        q = q.where(flt)
    w = db.scalar(q)
    if w is None:
        raise not_found("Комплекс не найден")
    return w


@router.get("/workouts", response_model=list[schemas.WorkoutOut])
def list_workouts(
    assigned_to_user_id: int | None = None, user: User = Depends(_readers), db: Session = Depends(get_db)
):
    q = select(Workout).options(_with_items()).order_by(Workout.id)
    flt = _visible_filter(db, user)
    if flt is not None:
        q = q.where(flt)
    if assigned_to_user_id is not None:
        q = q.where(Workout.assigned_to_user_id == assigned_to_user_id)
    return [workout_out(w) for w in db.scalars(q)]


@router.get("/workouts/{workout_id}", response_model=schemas.WorkoutOut)
def get_workout(workout_id: int, user: User = Depends(_readers), db: Session = Depends(get_db)):
    return workout_out(_load_visible(db, user, workout_id))


def _check_assignee(db: Session, actor: User, assignee_id: int | None) -> None:
    if assignee_id is None:
        return
    assignee = db.get(User, assignee_id)
    if assignee is None or assignee.role != Role.user:
        raise HTTPException(status.HTTP_400_BAD_REQUEST, "Назначать комплекс можно только пользователю")
    if actor.role == Role.coach and not has_active_connection(db, actor.id, assignee_id):
        raise forbidden("Пользователь не является вашим подопечным")


def _set_items(db: Session, workout: Workout, exercise_ids: list[int]) -> None:
    found = set(db.scalars(select(Exercise.id).where(Exercise.id.in_(exercise_ids))))
    missing = [i for i in exercise_ids if i not in found]
    if missing:
        raise HTTPException(status.HTTP_400_BAD_REQUEST, f"Нет упражнений с id {missing}")
    workout.items.clear()
    db.flush()
    for pos, ex_id in enumerate(exercise_ids, start=1):
        workout.items.append(WorkoutExercise(position=pos, exercise_id=ex_id))


@router.post("/workouts", response_model=schemas.WorkoutOut, status_code=201)
def create_workout(
    data: schemas.WorkoutIn,
    actor: User = Depends(require_roles(Role.coach, Role.admin)),
    db: Session = Depends(get_db),
):
    _check_assignee(db, actor, data.assigned_to_user_id)
    # Тренер создаёт coach_assigned, администратор — системные комплексы.
    is_coach = actor.role == Role.coach
    w = Workout(
        title=data.title,
        assigned_to_user_id=data.assigned_to_user_id,
        creator_id=actor.id if is_coach else None,
        type=WorkoutType.coach_assigned if is_coach else WorkoutType.system,
    )
    db.add(w)
    _set_items(db, w, data.exercise_ids)
    db.commit()
    return workout_out(_load_visible(db, actor, w.id))


def _own_workout(db: Session, actor: User, workout_id: int) -> Workout:
    w = db.scalar(select(Workout).options(_with_items()).where(Workout.id == workout_id))
    if w is None:
        raise not_found("Комплекс не найден")
    if actor.role == Role.coach and w.creator_id != actor.id:
        raise forbidden("Это не ваш комплекс")
    return w


@router.put("/workouts/{workout_id}", response_model=schemas.WorkoutOut)
def update_workout(
    workout_id: int,
    data: schemas.WorkoutIn,
    actor: User = Depends(require_roles(Role.coach, Role.admin)),
    db: Session = Depends(get_db),
):
    w = _own_workout(db, actor, workout_id)
    _check_assignee(db, actor, data.assigned_to_user_id)
    w.title = data.title
    w.assigned_to_user_id = data.assigned_to_user_id
    _set_items(db, w, data.exercise_ids)
    db.commit()
    db.expire_all()
    return workout_out(_load_visible(db, actor, w.id))


@router.delete("/workouts/{workout_id}", status_code=204)
def delete_workout(
    workout_id: int,
    actor: User = Depends(require_roles(Role.coach, Role.admin)),
    db: Session = Depends(get_db),
):
    db.delete(_own_workout(db, actor, workout_id))
    db.commit()
    return Response(status_code=204)


@router.post("/workouts/generate", response_model=schemas.WorkoutOut, status_code=201)
def generate(
    data: schemas.GenerateIn,
    for_user_id: int | None = None,
    actor: User = Depends(require_roles(Role.user, Role.admin)),
    db: Session = Depends(get_db),
):
    """Системный персональный комплекс (creator_id = NULL, type = system) по алгоритму.

    Пользователь запрашивает его для себя, администратор — для любого пользователя.
    Запись создаёт сервер, поэтому это не нарушает правило «пользователь только читает Workouts».
    """
    target_id = actor.id if actor.role == Role.user else (for_user_id or None)
    if target_id is not None:
        target = db.get(User, target_id)
        if target is None or target.role != Role.user:
            raise HTTPException(status.HTTP_400_BAD_REQUEST, "Комплекс генерируется для пользователя")
    exercises = list(db.scalars(select(Exercise)))
    picked = generate_workout(exercises, data.difficulty, data.target_duration_sec, seed=target_id)
    if not picked:
        raise HTTPException(status.HTTP_409_CONFLICT, "В справочнике нет подходящих упражнений")
    names = {"easy": "лёгкая", "medium": "средняя", "hard": "интенсивная"}
    w = Workout(
        title=f"Персональная разминка ({names[data.difficulty.value]}, ~{data.target_duration_sec // 60} мин)",
        creator_id=None,
        assigned_to_user_id=target_id,
        type=WorkoutType.system,
    )
    db.add(w)
    _set_items(db, w, [e.id for e in picked])
    db.commit()
    return workout_out(_load_visible(db, actor, w.id))


@router.get("/clients/workouts", response_model=list[schemas.WorkoutOut])
def coach_client_workouts(actor: User = Depends(require_roles(Role.coach)), db: Session = Depends(get_db)):
    """Комплексы тренера, назначенные его текущим подопечным (удобство для кабинета)."""
    ids = active_client_ids(db, actor.id)
    q = (
        select(Workout)
        .options(_with_items())
        .where(Workout.creator_id == actor.id, Workout.assigned_to_user_id.in_(ids))
        .order_by(Workout.id)
    )
    return [workout_out(w) for w in db.scalars(q)]
