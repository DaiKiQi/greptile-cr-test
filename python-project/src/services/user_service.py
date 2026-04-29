"""User service - user management and authentication.

Handles user creation, authentication, and profile management.
Sensitive data (passwords, tokens) is never logged in plaintext.
"""

from __future__ import annotations

import secrets
from datetime import datetime, timedelta, timezone
from decimal import Decimal
from typing import Optional

from src.dao.user_dao import UserDAO
from src.models import AuthToken, User, UserRole
from src.utils.config import get_config
from src.utils.helpers import generate_id, hash_password, mask_sensitive, validate_email
from src.utils.logger import get_logger

logger = get_logger(__name__)


class UserServiceError(Exception):
    """Base exception for user service errors."""
    pass


class UserNotFoundError(UserServiceError):
    """Raised when a user cannot be found."""
    pass


class AuthenticationError(UserServiceError):
    """Raised when authentication fails."""
    pass


class DuplicateEmailError(UserServiceError):
    """Raised when email is already registered."""
    pass


class UserService:
    """Service for user management and authentication."""

    def __init__(self, user_dao: UserDAO) -> None:
        self._user_dao = user_dao
        self._config = get_config()

    async def create_user(
        self,
        username: str,
        email: str,
        password: str,
        role: UserRole = UserRole.CUSTOMER,
    ) -> User:
        """Create a new user account.

        Validates the email format and uniqueness, hashes the password,
        and creates the user record.

        Args:
            username: Display name.
            email: Email address (must be unique).
            password: Plain text password (will be hashed).
            role: User role.

        Returns:
            The created User.

        Raises:
            UserServiceError: If validation fails.
            DuplicateEmailError: If email already registered.
        """
        if not username or len(username) < 2:
            raise UserServiceError("Username must be at least 2 characters")

        if not validate_email(email):
            raise UserServiceError(f"Invalid email format: {email}")

        if len(password) < 8:
            raise UserServiceError("Password must be at least 8 characters")

        existing = self._user_dao.get_user_by_email(email)
        if existing is not None:
            raise DuplicateEmailError(f"Email already registered: {email}")

        salt = secrets.token_hex(16)
        password_hash = hash_password(password, salt)
        # Store salt with hash for verification
        stored_hash = f"{salt}:{password_hash}"

        user = User(
            user_id=generate_id("usr"),
            username=username,
            email=email,
            password_hash=stored_hash,
            role=role,
            is_active=True,
            balance=Decimal("0"),
        )

        self._user_dao.create_user(user)
        logger.info(
            "User created",
            extra={"user_id": user.user_id, "email": mask_sensitive(email)},
        )
        return user

    async def authenticate(self, email: str, password: str) -> AuthToken:
        """Authenticate a user and return an access token.

        Args:
            email: User's email address.
            password: User's password.

        Returns:
            A valid AuthToken.

        Raises:
            AuthenticationError: If credentials are invalid.
        """
        user = self._user_dao.get_user_by_email(email)
        if user is None:
            raise AuthenticationError("Invalid credentials")

        if not user.is_active:
            raise AuthenticationError("Account is disabled")

        # Verify password
        parts = user.password_hash.split(":", 1)
        if len(parts) != 2:
            raise AuthenticationError("Invalid credentials")

        salt, stored_hash = parts
        computed_hash = hash_password(password, salt)
        if computed_hash != stored_hash:
            raise AuthenticationError("Invalid credentials")

        # Generate token
        token_value = secrets.token_hex(32)
        expiry = datetime.now(timezone.utc) + timedelta(
            seconds=self._config.auth.token_expiry_seconds
        )
        token = AuthToken(
            token=token_value,
            user_id=user.user_id,
            expires_at=expiry,
        )
        self._user_dao.store_token(token)

        logger.info(
            "User authenticated",
            extra={"user_id": user.user_id},
        )
        return token

    async def validate_token(self, token_value: str) -> User:
        """Validate an authentication token and return the associated user.

        Args:
            token_value: The token string to validate.

        Returns:
            The authenticated User.

        Raises:
            AuthenticationError: If token is invalid or expired.
        """
        token = self._user_dao.get_token(token_value)
        if token is None:
            raise AuthenticationError("Invalid token")

        if token.is_expired():
            raise AuthenticationError("Token has expired")

        user = self._user_dao.get_user(token.user_id)
        if user is None:
            raise AuthenticationError("User not found for token")

        if not user.is_active:
            raise AuthenticationError("Account is disabled")

        return user

    async def get_user(self, user_id: str) -> User:
        """Retrieve a user by ID.

        Args:
            user_id: The user identifier.

        Returns:
            The user.

        Raises:
            UserNotFoundError: If user not found.
        """
        user = self._user_dao.get_user(user_id)
        if user is None:
            raise UserNotFoundError(f"User not found: {user_id}")
        return user

    async def update_balance(self, user_id: str, amount: Decimal) -> User:
        """Update a user's balance.

        Args:
            user_id: The user identifier.
            amount: New balance amount.

        Returns:
            Updated user.

        Raises:
            UserNotFoundError: If user not found.
        """
        user = self._user_dao.get_user(user_id)
        if user is None:
            raise UserNotFoundError(f"User not found: {user_id}")

        self._user_dao.update_balance(user_id, amount)
        user.balance = amount
        logger.info(
            "Balance updated",
            extra={"user_id": user_id},
        )
        return user
