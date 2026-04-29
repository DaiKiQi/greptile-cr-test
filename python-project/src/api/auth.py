"""Authentication middleware for API endpoints.

Provides a decorator to enforce authentication on route handlers.
Uses cryptographically secure token generation via the secrets module.
"""

from __future__ import annotations

import functools
import secrets
from typing import Any, Callable, Optional

from src.services.user_service import UserService, AuthenticationError
from src.utils.logger import get_logger

logger = get_logger(__name__)


# Module-level reference, set during app initialization
_user_service: Optional[UserService] = None


def init_auth(user_service: UserService) -> None:
    """Initialize the auth module with required services.

    Args:
        user_service: The user service instance for token validation.
    """
    global _user_service
    _user_service = user_service


def require_auth(func: Callable) -> Callable:
    """Decorator that enforces authentication on an endpoint.

    Extracts the Bearer token from the Authorization header, validates it,
    and injects the authenticated user into the request context.

    The decorated function must accept a `request` parameter that has
    a `headers` dict-like attribute.

    Usage:
        @require_auth
        async def my_endpoint(request, user):
            ...
    """

    @functools.wraps(func)
    async def wrapper(request: Any, *args: Any, **kwargs: Any) -> Any:
        if _user_service is None:
            raise RuntimeError("Auth module not initialized")

        auth_header = getattr(request, "headers", {}).get("authorization", "")
        if not auth_header.startswith("Bearer "):
            return {"error": "Missing or invalid authorization header"}, 401

        token_value = auth_header[7:]  # Strip "Bearer " prefix
        try:
            user = await _user_service.validate_token(token_value)
        except AuthenticationError as exc:
            logger.warning(
                "Authentication failed",
                extra={"reason": str(exc)},
            )
            return {"error": str(exc)}, 401

        return await func(request, user=user, *args, **kwargs)

    return wrapper


def require_role(*roles: str) -> Callable:
    """Decorator that enforces role-based access control.

    Must be used after @require_auth. Checks that the authenticated user
    has one of the specified roles.

    Args:
        *roles: Allowed role names.

    Usage:
        @require_auth
        @require_role("admin")
        async def admin_endpoint(request, user):
            ...
    """

    def decorator(func: Callable) -> Callable:
        @functools.wraps(func)
        async def wrapper(request: Any, user: Any = None, *args: Any, **kwargs: Any) -> Any:
            if user is None:
                return {"error": "Authentication required"}, 401
            if user.role.value not in roles:
                logger.warning(
                    "Access denied - insufficient role",
                    extra={"user_id": user.user_id, "role": user.role.value},
                )
                return {"error": "Insufficient permissions"}, 403
            return await func(request, user=user, *args, **kwargs)

        return wrapper

    return decorator


def generate_api_key() -> str:
    """Generate a cryptographically secure API key.

    Returns:
        A 64-character hex string generated using the secrets module.
    """
    return secrets.token_hex(32)
