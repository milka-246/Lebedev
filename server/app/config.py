import os
from dataclasses import dataclass


@dataclass(frozen=True)
class Settings:
    database_url: str = os.getenv("DATABASE_URL", "sqlite:///./warmup.db")
    jwt_secret: str = os.getenv("JWT_SECRET", "dev-secret-change-me")
    jwt_ttl_hours: int = int(os.getenv("JWT_TTL_HOURS", "720"))
    seed_demo: bool = os.getenv("SEED_DEMO", "true").lower() in ("1", "true", "yes")
    default_sit_limit_minutes: int = 30


settings = Settings()
