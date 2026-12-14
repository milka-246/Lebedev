"""Точка входа сервера WarmUp Time: REST API /api/v1 и веб-панель администратора /admin."""

import logging
from contextlib import asynccontextmanager
from pathlib import Path

from fastapi import FastAPI, Request
from fastapi.responses import RedirectResponse
from fastapi.staticfiles import StaticFiles

from .config import settings
from .db import SessionLocal
from .routers import activity, connections, users, workouts

log = logging.getLogger("warmup")
SERVER_DIR = Path(__file__).resolve().parent.parent


def run_migrations() -> None:
    from alembic import command
    from alembic.config import Config

    cfg = Config(str(SERVER_DIR / "alembic.ini"))
    cfg.set_main_option("script_location", str(SERVER_DIR / "migrations"))
    cfg.set_main_option("sqlalchemy.url", settings.database_url)
    command.upgrade(cfg, "head")


@asynccontextmanager
async def lifespan(_: FastAPI):
    run_migrations()
    if settings.seed_demo:
        from .seed import seed_demo

        with SessionLocal() as db:
            if seed_demo(db):
                log.warning("БД заполнена демо-данными (пароль учёток: demo123)")
    yield


def create_app(migrate: bool = True) -> FastAPI:
    app = FastAPI(
        title="WarmUp Time API",
        version="0.2.0",
        description="Серверная часть WarmUp Time: учётные записи, роли, комплексы, активность.",
        lifespan=lifespan if migrate else None,
    )

    @app.middleware("http")
    async def method_override(request: Request, call_next):
        # HttpURLConnection на JVM не умеет PATCH: клиент шлёт POST с заголовком X-HTTP-Method-Override.
        override = request.headers.get("x-http-method-override", "").upper()
        if request.method == "POST" and override in ("PATCH", "PUT", "DELETE"):
            request.scope["method"] = override
        return await call_next(request)

    for r in (users.router, workouts.router, activity.router, connections.router):
        app.include_router(r, prefix="/api/v1")

    @app.get("/api/v1/health", tags=["service"])
    def health():
        return {"status": "ok"}

    app.mount("/admin", StaticFiles(directory=Path(__file__).parent / "static" / "admin", html=True), name="admin")

    @app.get("/", include_in_schema=False)
    def root():
        return RedirectResponse("/admin/")

    return app


app = create_app()
