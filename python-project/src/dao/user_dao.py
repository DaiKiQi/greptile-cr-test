"""User data access operations.

All queries use parameterized binding. Password hashes are never logged.
"""

from __future__ import annotations

import sqlite3
from contextlib import contextmanager
from decimal import Decimal
from typing import Generator, Optional

from src.models import AuthToken, User, UserRole
from src.utils.logger import get_logger

logger = get_logger(__name__)


class UserDAO:
    """Data access object for user and authentication operations."""

    def __init__(self, db_path: str = "ecommerce.db") -> None:
        self._db_path = db_path

    @contextmanager
    def _get_connection(self) -> Generator[sqlite3.Connection, None, None]:
        conn = sqlite3.connect(self._db_path)
        conn.row_factory = sqlite3.Row
        try:
            yield conn
        finally:
            conn.close()

    def create_user(self, user: User) -> str:
        """Insert a new user record.

        Args:
            user: User to create.

        Returns:
            The user ID.
        """
        sql = """
            INSERT INTO users (user_id, username, email, password_hash,
                              role, is_active, created_at, balance)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
        """
        params = (
            user.user_id,
            user.username,
            user.email,
            user.password_hash,
            user.role.value,
            int(user.is_active),
            user.created_at.isoformat(),
            str(user.balance),
        )
        with self._get_connection() as conn:
            conn.execute(sql, params)
            conn.commit()
        logger.info("User created", extra={"user_id": user.user_id})
        return user.user_id

    def get_user(self, user_id: str) -> Optional[User]:
        """Fetch a user by ID.

        Args:
            user_id: The user identifier.

        Returns:
            User if found, None otherwise.
        """
        sql = "SELECT * FROM users WHERE user_id = ?"
        with self._get_connection() as conn:
            row = conn.execute(sql, (user_id,)).fetchone()
            if row is None:
                return None
            return self._row_to_user(row)

    def get_user_by_email(self, email: str) -> Optional[User]:
        """Fetch a user by email address.

        Args:
            email: Email address to look up.

        Returns:
            User if found, None otherwise.
        """
        sql = "SELECT * FROM users WHERE email = ?"
        with self._get_connection() as conn:
            row = conn.execute(sql, (email,)).fetchone()
            if row is None:
                return None
            return self._row_to_user(row)

    def update_balance(
        self,
        user_id: str,
        new_balance: Decimal,
        conn: Optional[sqlite3.Connection] = None,
    ) -> bool:
        """Update a user's account balance.

        Args:
            user_id: The user identifier.
            new_balance: New balance value.
            conn: Optional existing connection for transaction support.

        Returns:
            True if updated successfully.
        """
        sql = "UPDATE users SET balance = ? WHERE user_id = ?"
        params = (str(new_balance), user_id)
        if conn is not None:
            cursor = conn.execute(sql, params)
            return cursor.rowcount > 0
        else:
            with self._get_connection() as c:
                cursor = c.execute(sql, params)
                c.commit()
                return cursor.rowcount > 0

    def deduct_balance(
        self,
        user_id: str,
        amount: Decimal,
        conn: Optional[sqlite3.Connection] = None,
    ) -> bool:
        """Deduct an amount from user's balance atomically.

        Args:
            user_id: The user identifier.
            amount: Amount to deduct.
            conn: Optional existing connection for transaction support.

        Returns:
            True if balance was sufficient and deduction succeeded.
        """
        sql = """
            UPDATE users SET balance = balance - ?
            WHERE user_id = ? AND balance >= ?
        """
        params = (str(amount), user_id, str(amount))
        if conn is not None:
            cursor = conn.execute(sql, params)
            return cursor.rowcount > 0
        else:
            with self._get_connection() as c:
                cursor = c.execute(sql, params)
                c.commit()
                return cursor.rowcount > 0

    def credit_balance(
        self,
        user_id: str,
        amount: Decimal,
        conn: Optional[sqlite3.Connection] = None,
    ) -> bool:
        """Credit an amount to user's balance.

        Args:
            user_id: The user identifier.
            amount: Amount to credit.
            conn: Optional existing connection for transaction support.

        Returns:
            True if updated successfully.
        """
        sql = "UPDATE users SET balance = balance + ? WHERE user_id = ?"
        params = (str(amount), user_id)
        if conn is not None:
            cursor = conn.execute(sql, params)
            return cursor.rowcount > 0
        else:
            with self._get_connection() as c:
                cursor = c.execute(sql, params)
                c.commit()
                return cursor.rowcount > 0

    def store_token(self, token: AuthToken) -> None:
        """Store an authentication token.

        Args:
            token: Token to store.
        """
        sql = """
            INSERT INTO auth_tokens (token, user_id, expires_at, created_at)
            VALUES (?, ?, ?, ?)
        """
        params = (
            token.token,
            token.user_id,
            token.expires_at.isoformat(),
            token.created_at.isoformat(),
        )
        with self._get_connection() as conn:
            conn.execute(sql, params)
            conn.commit()

    def get_token(self, token_value: str) -> Optional[AuthToken]:
        """Fetch a token record.

        Args:
            token_value: The token string.

        Returns:
            AuthToken if found, None otherwise.
        """
        sql = "SELECT * FROM auth_tokens WHERE token = ?"
        with self._get_connection() as conn:
            row = conn.execute(sql, (token_value,)).fetchone()
            if row is None:
                return None
            from datetime import datetime
            return AuthToken(
                token=row["token"],
                user_id=row["user_id"],
                expires_at=datetime.fromisoformat(row["expires_at"]),
                created_at=datetime.fromisoformat(row["created_at"]),
            )

    def delete_expired_tokens(self) -> int:
        """Remove all expired tokens.

        Returns:
            Number of tokens deleted.
        """
        sql = "DELETE FROM auth_tokens WHERE expires_at < datetime('now')"
        with self._get_connection() as conn:
            cursor = conn.execute(sql)
            conn.commit()
            return cursor.rowcount

    def _row_to_user(self, row: sqlite3.Row) -> User:
        return User(
            user_id=row["user_id"],
            username=row["username"],
            email=row["email"],
            password_hash=row["password_hash"],
            role=UserRole(row["role"]),
            is_active=bool(row["is_active"]),
            balance=Decimal(row["balance"]),
        )
