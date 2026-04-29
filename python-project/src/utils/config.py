"""Configuration management with environment variable overrides.

Provides centralized configuration with sensible defaults and the ability
to override any value through environment variables.
"""

from __future__ import annotations

import os
from dataclasses import dataclass, field
from typing import Optional


@dataclass(frozen=True)
class DatabaseConfig:
    """Database connection configuration."""

    host: str = "localhost"
    port: int = 5432
    name: str = "ecommerce"
    user: str = "app_user"
    password: str = ""  # Must be set via environment variable
    pool_min_size: int = 5
    pool_max_size: int = 20
    connection_timeout: int = 30
    query_timeout: int = 60

    @property
    def dsn(self) -> str:
        return f"postgresql://{self.user}:{self.password}@{self.host}:{self.port}/{self.name}"


@dataclass(frozen=True)
class CacheConfig:
    """Cache configuration."""

    default_ttl: int = 300  # 5 minutes
    max_size: int = 1000
    enabled: bool = True


@dataclass(frozen=True)
class AuthConfig:
    """Authentication configuration."""

    token_expiry_seconds: int = 3600  # 1 hour
    secret_key: str = ""  # Must be set via environment variable
    algorithm: str = "HS256"
    max_login_attempts: int = 5
    lockout_duration_seconds: int = 900  # 15 minutes


@dataclass(frozen=True)
class NotificationConfig:
    """External notification service configuration."""

    smtp_host: str = "smtp.example.com"
    smtp_port: int = 587
    webhook_url: str = ""
    request_timeout: int = 30  # seconds
    max_retries: int = 3
    retry_delay: int = 5  # seconds


@dataclass(frozen=True)
class AppConfig:
    """Main application configuration."""

    debug: bool = False
    log_level: str = "INFO"
    host: str = "0.0.0.0"
    port: int = 8000
    database: DatabaseConfig = field(default_factory=DatabaseConfig)
    cache: CacheConfig = field(default_factory=CacheConfig)
    auth: AuthConfig = field(default_factory=AuthConfig)
    notification: NotificationConfig = field(default_factory=NotificationConfig)


def _get_env(key: str, default: str) -> str:
    """Get environment variable with fallback default."""
    return os.environ.get(key, default)


def _get_env_int(key: str, default: int) -> int:
    """Get environment variable as integer with fallback default."""
    raw = os.environ.get(key)
    if raw is None:
        return default
    try:
        return int(raw)
    except ValueError:
        return default


def _get_env_bool(key: str, default: bool) -> bool:
    """Get environment variable as boolean with fallback default."""
    raw = os.environ.get(key)
    if raw is None:
        return default
    return raw.lower() in ("true", "1", "yes")


def load_config() -> AppConfig:
    """Load application configuration from environment variables.

    Environment variables override the defaults. Uses the naming convention:
    APP_<SECTION>_<KEY> for nested configs, APP_<KEY> for top-level.

    Returns:
        Fully resolved AppConfig instance.
    """
    db_config = DatabaseConfig(
        host=_get_env("APP_DB_HOST", "localhost"),
        port=_get_env_int("APP_DB_PORT", 5432),
        name=_get_env("APP_DB_NAME", "ecommerce"),
        user=_get_env("APP_DB_USER", "app_user"),
        password=_get_env("APP_DB_PASSWORD", ""),
        pool_min_size=_get_env_int("APP_DB_POOL_MIN", 5),
        pool_max_size=_get_env_int("APP_DB_POOL_MAX", 20),
        connection_timeout=_get_env_int("APP_DB_CONN_TIMEOUT", 30),
        query_timeout=_get_env_int("APP_DB_QUERY_TIMEOUT", 60),
    )

    cache_config = CacheConfig(
        default_ttl=_get_env_int("APP_CACHE_TTL", 300),
        max_size=_get_env_int("APP_CACHE_MAX_SIZE", 1000),
        enabled=_get_env_bool("APP_CACHE_ENABLED", True),
    )

    auth_config = AuthConfig(
        token_expiry_seconds=_get_env_int("APP_AUTH_TOKEN_EXPIRY", 3600),
        secret_key=_get_env("APP_AUTH_SECRET_KEY", ""),
        algorithm=_get_env("APP_AUTH_ALGORITHM", "HS256"),
        max_login_attempts=_get_env_int("APP_AUTH_MAX_ATTEMPTS", 5),
        lockout_duration_seconds=_get_env_int("APP_AUTH_LOCKOUT_DURATION", 900),
    )

    notification_config = NotificationConfig(
        smtp_host=_get_env("APP_SMTP_HOST", "smtp.example.com"),
        smtp_port=_get_env_int("APP_SMTP_PORT", 587),
        webhook_url=_get_env("APP_WEBHOOK_URL", ""),
        request_timeout=_get_env_int("APP_NOTIFICATION_TIMEOUT", 30),
        max_retries=_get_env_int("APP_NOTIFICATION_MAX_RETRIES", 3),
        retry_delay=_get_env_int("APP_NOTIFICATION_RETRY_DELAY", 5),
    )

    return AppConfig(
        debug=_get_env_bool("APP_DEBUG", False),
        log_level=_get_env("APP_LOG_LEVEL", "INFO"),
        host=_get_env("APP_HOST", "0.0.0.0"),
        port=_get_env_int("APP_PORT", 8000),
        database=db_config,
        cache=cache_config,
        auth=auth_config,
        notification=notification_config,
    )


# Module-level singleton
_config: Optional[AppConfig] = None


def get_config() -> AppConfig:
    """Get the application configuration singleton.

    Returns:
        The application configuration instance.
    """
    global _config
    if _config is None:
        _config = load_config()
    return _config
