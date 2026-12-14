import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine, event, select
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

from app.db import Base, get_db
from app.main import create_app
from app.models import User
from app.seed import DEMO_PASSWORD, seed_demo


@pytest.fixture()
def db_factory():
    engine = create_engine("sqlite://", connect_args={"check_same_thread": False}, poolclass=StaticPool)

    @event.listens_for(engine, "connect")
    def _fk_on(dbapi_conn, _):
        dbapi_conn.execute("PRAGMA foreign_keys=ON")

    Base.metadata.create_all(engine)
    factory = sessionmaker(bind=engine, autoflush=False, expire_on_commit=False)
    with factory() as db:
        seed_demo(db)
    yield factory
    engine.dispose()


@pytest.fixture()
def client(db_factory):
    app = create_app(migrate=False)

    def override():
        db = db_factory()
        try:
            yield db
        finally:
            db.close()

    app.dependency_overrides[get_db] = override
    with TestClient(app) as c:
        yield c


class Api:
    """Тонкая обёртка: запросы от имени конкретной учётной записи."""

    def __init__(self, client: TestClient, token: str, user: dict):
        self.c = client
        self.headers = {"Authorization": f"Bearer {token}"}
        self.user = user
        self.id = user["id"]

    def get(self, url, **kw):
        return self.c.get("/api/v1" + url, headers=self.headers, **kw)

    def post(self, url, json=None, **kw):
        return self.c.post("/api/v1" + url, json=json, headers=self.headers, **kw)

    def put(self, url, json=None, **kw):
        return self.c.put("/api/v1" + url, json=json, headers=self.headers, **kw)

    def patch(self, url, json=None, **kw):
        return self.c.patch("/api/v1" + url, json=json, headers=self.headers, **kw)

    def delete(self, url, **kw):
        return self.c.delete("/api/v1" + url, headers=self.headers, **kw)


def login(client: TestClient, email: str, password: str = DEMO_PASSWORD) -> Api:
    r = client.post("/api/v1/auth/login", json={"email": email, "password": password})
    assert r.status_code == 200, r.text
    body = r.json()
    return Api(client, body["access_token"], body["user"])


@pytest.fixture()
def admin(client):
    return login(client, "admin@warmup.local")


@pytest.fixture()
def coach(client):
    return login(client, "coach@warmup.local")


@pytest.fixture()
def doctor(client):
    return login(client, "doctor@warmup.local")


@pytest.fixture()
def user(client):
    return login(client, "user@warmup.local")


@pytest.fixture()
def user2(client):
    """Пользователь, у которого с тренером связь pending, а с врачом связи нет."""
    return login(client, "user2@warmup.local")


@pytest.fixture()
def ids(db_factory):
    with db_factory() as db:
        return {u.email.split("@")[0]: u.id for u in db.scalars(select(User))}
