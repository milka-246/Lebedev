"""Учётные записи (Users) и профили (UserProfiles)."""

from fastapi import APIRouter, Depends, HTTPException, Response, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from .. import schemas
from ..access import ensure_can_read_user_data
from ..config import settings
from ..db import get_db
from ..models import Role, User, UserProfile
from ..security import (
    create_token,
    current_user,
    forbidden,
    hash_password,
    not_found,
    require_roles,
    verify_password,
)

router = APIRouter(tags=["users"])


def _email_taken(db: Session, email: str, except_id: int | None = None) -> bool:
    q = select(User.id).where(User.email == email.lower())
    if except_id is not None:
        q = q.where(User.id != except_id)
    return db.scalar(q) is not None


def _create_user(db: Session, data: schemas.RegisterIn, is_active: bool = True) -> User:
    if _email_taken(db, data.email):
        raise HTTPException(status.HTTP_409_CONFLICT, "Пользователь с таким email уже есть")
    user = User(
        email=data.email.lower(),
        password_hash=hash_password(data.password),
        role=data.role,
        first_name=data.first_name,
        last_name=data.last_name,
        is_active=is_active,
    )
    db.add(user)
    db.flush()
    if user.role == Role.user:
        db.add(UserProfile(user_id=user.id, max_sitting_limit_minutes=settings.default_sit_limit_minutes))
    db.commit()
    db.refresh(user)
    return user


# --- Вход и регистрация ---------------------------------------------------------


@router.post("/auth/register", response_model=schemas.TokenOut, status_code=201)
def register(data: schemas.RegisterIn, db: Session = Depends(get_db)):
    if data.role == Role.admin:
        raise forbidden("Администратора создаёт только администратор")
    user = _create_user(db, data)
    return schemas.TokenOut(access_token=create_token(user), user=user)


@router.post("/auth/login", response_model=schemas.TokenOut)
def login(data: schemas.LoginIn, db: Session = Depends(get_db)):
    user = db.scalar(select(User).where(User.email == data.email.lower()))
    if user is None or not verify_password(data.password, user.password_hash):
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "Неверный email или пароль")
    if not user.is_active:
        raise forbidden("Учётная запись заблокирована")
    return schemas.TokenOut(access_token=create_token(user), user=user)


# --- Своя учётная запись ---------------------------------------------------------


@router.get("/users/me", response_model=schemas.UserOut)
def get_me(user: User = Depends(current_user)):
    return user


@router.patch("/users/me", response_model=schemas.UserOut)
def update_me(data: schemas.MeUpdate, user: User = Depends(current_user), db: Session = Depends(get_db)):
    if data.first_name is not None:
        user.first_name = data.first_name
    if data.last_name is not None:
        user.last_name = data.last_name
    if data.password is not None:
        user.password_hash = hash_password(data.password)
    db.commit()
    return user


# --- Чужие учётные записи ---------------------------------------------------------


@router.get("/users/{user_id}", response_model=schemas.UserOut)
def get_user(user_id: int, actor: User = Depends(current_user), db: Session = Depends(get_db)):
    ensure_can_read_user_data(db, actor, user_id)
    user = db.get(User, user_id)
    if user is None:
        raise not_found("Пользователь не найден")
    return user


@router.get("/users", response_model=list[schemas.UserOut])
def list_users(
    role: Role | None = None,
    q: str | None = None,
    _: User = Depends(require_roles(Role.admin)),
    db: Session = Depends(get_db),
):
    query = select(User).order_by(User.id)
    if role is not None:
        query = query.where(User.role == role)
    if q:
        like = f"%{q.lower()}%"
        query = query.where(User.email.ilike(like) | User.first_name.ilike(like) | User.last_name.ilike(like))
    return list(db.scalars(query))


@router.post("/users", response_model=schemas.UserOut, status_code=201)
def admin_create_user(
    data: schemas.AdminUserCreate, _: User = Depends(require_roles(Role.admin)), db: Session = Depends(get_db)
):
    return _create_user(db, data, is_active=data.is_active)


@router.patch("/users/{user_id}", response_model=schemas.UserOut)
def admin_update_user(
    user_id: int,
    data: schemas.AdminUserUpdate,
    admin: User = Depends(require_roles(Role.admin)),
    db: Session = Depends(get_db),
):
    user = db.get(User, user_id)
    if user is None:
        raise not_found("Пользователь не найден")
    if user.id == admin.id and (data.is_active is False or (data.role and data.role != Role.admin)):
        raise HTTPException(status.HTTP_400_BAD_REQUEST, "Нельзя заблокировать себя или снять с себя роль администратора")
    if data.email is not None:
        if _email_taken(db, data.email, except_id=user.id):
            raise HTTPException(status.HTTP_409_CONFLICT, "Пользователь с таким email уже есть")
        user.email = data.email.lower()
    for field in ("first_name", "last_name", "role", "is_active"):
        value = getattr(data, field)
        if value is not None:
            setattr(user, field, value)
    if data.password is not None:
        user.password_hash = hash_password(data.password)
    if user.role == Role.user and user.profile is None:
        db.add(UserProfile(user_id=user.id, max_sitting_limit_minutes=settings.default_sit_limit_minutes))
    db.commit()
    db.refresh(user)
    return user


@router.delete("/users/{user_id}", status_code=204)
def admin_delete_user(user_id: int, admin: User = Depends(require_roles(Role.admin)), db: Session = Depends(get_db)):
    user = db.get(User, user_id)
    if user is None:
        raise not_found("Пользователь не найден")
    if user.id == admin.id:
        raise HTTPException(status.HTTP_400_BAD_REQUEST, "Нельзя удалить себя")
    db.delete(user)
    db.commit()
    return Response(status_code=204)


# --- Профили ---------------------------------------------------------------------


def _profile_or_404(db: Session, user_id: int) -> UserProfile:
    profile = db.scalar(select(UserProfile).where(UserProfile.user_id == user_id))
    if profile is None:
        raise not_found("Профиль не найден")
    return profile


@router.get("/users/{user_id}/profile", response_model=schemas.ProfileOut)
def get_profile(user_id: int, actor: User = Depends(current_user), db: Session = Depends(get_db)):
    ensure_can_read_user_data(db, actor, user_id)
    out = schemas.ProfileOut.model_validate(_profile_or_404(db, user_id))
    # CR-001: медицинские ограничения видит врач (и сам пользователь), тренеру они не показываются.
    if actor.role == Role.coach:
        out.medical_restrictions = None
    return out


@router.put("/users/{user_id}/profile", response_model=schemas.ProfileOut)
def put_profile(
    user_id: int, data: schemas.ProfileIn, actor: User = Depends(current_user), db: Session = Depends(get_db)
):
    """Владелец и админ меняют любые поля; врач — только max_sitting_limit_minutes пациента."""
    fields = data.model_dump(exclude_unset=True)
    if actor.role == Role.doctor and actor.id != user_id:
        ensure_can_read_user_data(db, actor, user_id)
        if set(fields) - {"max_sitting_limit_minutes"}:
            raise forbidden("Врач может менять только лимит сидения пациента")
    elif not (actor.id == user_id or actor.role == Role.admin):
        raise forbidden()

    owner = db.get(User, user_id)
    if owner is None:
        raise not_found("Пользователь не найден")
    profile = db.scalar(select(UserProfile).where(UserProfile.user_id == user_id))
    if profile is None:
        profile = UserProfile(user_id=user_id, max_sitting_limit_minutes=settings.default_sit_limit_minutes)
        db.add(profile)
    for field, value in fields.items():
        if field == "max_sitting_limit_minutes" and value is None:
            continue
        setattr(profile, field, value)
    db.commit()
    db.refresh(profile)
    return profile


@router.delete("/users/{user_id}/profile", status_code=204)
def delete_profile(user_id: int, actor: User = Depends(current_user), db: Session = Depends(get_db)):
    if not (actor.id == user_id or actor.role == Role.admin):
        raise forbidden()
    db.delete(_profile_or_404(db, user_id))
    db.commit()
    return Response(status_code=204)
