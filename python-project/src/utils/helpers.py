"""General utility functions used across the application.

Contains helpers for ID generation, date formatting, amount validation,
and other cross-cutting concerns.
"""

from __future__ import annotations

import hashlib
import re
import uuid
from datetime import datetime, timezone
from decimal import Decimal, InvalidOperation
from typing import Any, Optional


def generate_id(prefix: str = "") -> str:
    """Generate a unique identifier with optional prefix.

    Args:
        prefix: Optional prefix for the ID (e.g., 'ord', 'pay').

    Returns:
        A unique string identifier.
    """
    uid = str(uuid.uuid4()).replace("-", "")[:16]
    if prefix:
        return f"{prefix}_{uid}"
    return uid


def utc_now() -> datetime:
    """Get the current UTC timestamp.

    Returns:
        Timezone-aware UTC datetime.
    """
    return datetime.now(timezone.utc)


def format_timestamp(dt: datetime) -> str:
    """Format a datetime to ISO 8601 string.

    Args:
        dt: Datetime to format.

    Returns:
        ISO 8601 formatted string.
    """
    return dt.strftime("%Y-%m-%dT%H:%M:%SZ")


def parse_decimal(value: Any) -> Optional[Decimal]:
    """Safely parse a value into a Decimal.

    Args:
        value: Value to parse (str, int, float, or Decimal).

    Returns:
        Decimal representation, or None if parsing fails.
    """
    if isinstance(value, Decimal):
        return value
    try:
        return Decimal(str(value))
    except (InvalidOperation, ValueError, TypeError):
        return None


def validate_email(email: str) -> bool:
    """Validate an email address format.

    Args:
        email: Email address to validate.

    Returns:
        True if the email format is valid.
    """
    pattern = r"^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}$"
    return bool(re.match(pattern, email))


def validate_amount(amount: Decimal) -> bool:
    """Validate that an amount is positive and has at most 2 decimal places.

    Args:
        amount: The monetary amount to validate.

    Returns:
        True if the amount is valid.
    """
    if amount <= Decimal("0"):
        return False
    # Check decimal places
    if amount.as_tuple().exponent < -2:
        return False
    return True


def hash_password(password: str, salt: str) -> str:
    """Hash a password with a salt using SHA-256.

    Args:
        password: Plain text password.
        salt: Salt value.

    Returns:
        Hexadecimal hash string.
    """
    combined = f"{salt}:{password}"
    return hashlib.sha256(combined.encode("utf-8")).hexdigest()


def mask_sensitive(value: str, visible_chars: int = 4) -> str:
    """Mask sensitive data, showing only the last few characters.

    Args:
        value: The sensitive string to mask.
        visible_chars: Number of trailing characters to leave visible.

    Returns:
        Masked string like '****1234'.
    """
    if len(value) <= visible_chars:
        return "*" * len(value)
    masked_length = len(value) - visible_chars
    return "*" * masked_length + value[-visible_chars:]


def paginate_list(
    items: list[Any],
    page: int = 1,
    page_size: int = 20,
) -> dict[str, Any]:
    """Paginate a list of items.

    Args:
        items: Full list to paginate.
        page: Page number (1-indexed).
        page_size: Number of items per page.

    Returns:
        Dict with 'items', 'page', 'page_size', 'total', 'total_pages'.
    """
    total = len(items)
    total_pages = (total + page_size - 1) // page_size if total > 0 else 0
    start = (page - 1) * page_size
    end = start + page_size
    return {
        "items": items[start:end],
        "page": page,
        "page_size": page_size,
        "total": total,
        "total_pages": total_pages,
    }
