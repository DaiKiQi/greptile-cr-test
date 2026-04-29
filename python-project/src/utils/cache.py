"""Simple in-memory cache with TTL support.

Provides a thread-safe cache for frequently accessed data such as
user sessions, configuration lookups, and query results.
"""

from __future__ import annotations

import asyncio
import time
from dataclasses import dataclass, field
from typing import Any, Optional


@dataclass
class CacheEntry:
    """A single cache entry with expiration tracking."""

    value: Any
    expires_at: float
    created_at: float = field(default_factory=time.monotonic)

    def is_expired(self) -> bool:
        return time.monotonic() > self.expires_at


class TTLCache:
    """In-memory cache with time-to-live expiration.

    Not intended for distributed use. Suitable for single-process caching
    of user sessions, config lookups, and similar short-lived data.
    """

    def __init__(self, default_ttl: int = 300, max_size: int = 1000) -> None:
        self._store: dict[str, CacheEntry] = {}
        self._default_ttl = default_ttl
        self._max_size = max_size
        self._lock = asyncio.Lock()
        self._hits = 0
        self._misses = 0

    async def get(self, key: str) -> Optional[Any]:
        """Retrieve a value from the cache.

        Args:
            key: Cache key.

        Returns:
            The cached value, or None if not found or expired.
        """
        async with self._lock:
            entry = self._store.get(key)
            if entry is None:
                self._misses += 1
                return None
            if entry.is_expired():
                del self._store[key]
                self._misses += 1
                return None
            self._hits += 1
            return entry.value

    async def set(self, key: str, value: Any, ttl: Optional[int] = None) -> None:
        """Store a value in the cache.

        Args:
            key: Cache key.
            value: Value to store.
            ttl: Time-to-live in seconds. Uses default if not specified.
        """
        effective_ttl = ttl if ttl is not None else self._default_ttl
        async with self._lock:
            if len(self._store) >= self._max_size:
                await self._evict_expired()
            if len(self._store) >= self._max_size:
                oldest_key = min(self._store, key=lambda k: self._store[k].created_at)
                del self._store[oldest_key]
            self._store[key] = CacheEntry(
                value=value,
                expires_at=time.monotonic() + effective_ttl,
            )

    async def delete(self, key: str) -> bool:
        """Remove a key from the cache.

        Args:
            key: Cache key to remove.

        Returns:
            True if the key was found and removed, False otherwise.
        """
        async with self._lock:
            if key in self._store:
                del self._store[key]
                return True
            return False

    async def clear(self) -> None:
        """Remove all entries from the cache."""
        async with self._lock:
            self._store.clear()
            self._hits = 0
            self._misses = 0

    async def _evict_expired(self) -> None:
        """Remove all expired entries from the cache."""
        now = time.monotonic()
        expired_keys = [
            key for key, entry in self._store.items() if now > entry.expires_at
        ]
        for key in expired_keys:
            del self._store[key]

    @property
    def stats(self) -> dict[str, int]:
        """Return cache hit/miss statistics."""
        return {
            "hits": self._hits,
            "misses": self._misses,
            "size": len(self._store),
        }
