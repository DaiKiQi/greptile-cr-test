"""Order data access operations.

All queries use parameterized binding to prevent SQL injection.
Connection management uses context managers for proper resource cleanup.
"""

from __future__ import annotations

import sqlite3
from contextlib import contextmanager
from decimal import Decimal
from typing import Any, Generator, Optional

from src.models import Order, OrderItem, OrderStatus
from src.utils.logger import get_logger

logger = get_logger(__name__)


class OrderDAO:
    """Data access object for order operations."""

    def __init__(self, db_path: str = "ecommerce.db") -> None:
        self._db_path = db_path

    @contextmanager
    def _get_connection(self) -> Generator[sqlite3.Connection, None, None]:
        """Get a database connection with proper cleanup.

        Yields:
            SQLite connection with row factory configured.
        """
        conn = sqlite3.connect(self._db_path)
        conn.row_factory = sqlite3.Row
        try:
            yield conn
        finally:
            conn.close()

    def create_order(self, order: Order, conn: Optional[sqlite3.Connection] = None) -> str:
        """Insert a new order into the database.

        Args:
            order: Order to create.
            conn: Optional existing connection (for transaction support).

        Returns:
            The order ID of the created order.
        """
        sql = """
            INSERT INTO orders (order_id, user_id, status, total_amount,
                               shipping_address, notes, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
        """
        params = (
            order.order_id,
            order.user_id,
            order.status.value,
            str(order.total_amount),
            order.shipping_address,
            order.notes,
            order.created_at.isoformat(),
            order.updated_at.isoformat(),
        )

        if conn is not None:
            conn.execute(sql, params)
            self._insert_order_items(conn, order.order_id, order.items)
        else:
            with self._get_connection() as c:
                c.execute(sql, params)
                self._insert_order_items(c, order.order_id, order.items)
                c.commit()

        logger.info("Order created", extra={"order_id": order.order_id})
        return order.order_id

    def _insert_order_items(
        self,
        conn: sqlite3.Connection,
        order_id: str,
        items: list[OrderItem],
    ) -> None:
        """Insert order items for a given order.

        Args:
            conn: Database connection.
            order_id: Parent order ID.
            items: List of items to insert.
        """
        sql = """
            INSERT INTO order_items (item_id, order_id, product_id, product_name,
                                    quantity, unit_price)
            VALUES (?, ?, ?, ?, ?, ?)
        """
        for item in items:
            conn.execute(sql, (
                item.item_id,
                order_id,
                item.product_id,
                item.product_name,
                item.quantity,
                str(item.unit_price),
            ))

    def get_order(self, order_id: str) -> Optional[Order]:
        """Fetch an order by ID.

        Args:
            order_id: The order identifier.

        Returns:
            Order if found, None otherwise.
        """
        sql = "SELECT * FROM orders WHERE order_id = ?"
        with self._get_connection() as conn:
            row = conn.execute(sql, (order_id,)).fetchone()
            if row is None:
                return None
            items = self._get_order_items(conn, order_id)
            return self._row_to_order(row, items)

    def _get_order_items(
        self, conn: sqlite3.Connection, order_id: str
    ) -> list[OrderItem]:
        """Fetch all items for an order.

        Args:
            conn: Database connection.
            order_id: The order identifier.

        Returns:
            List of order items.
        """
        sql = "SELECT * FROM order_items WHERE order_id = ?"
        rows = conn.execute(sql, (order_id,)).fetchall()
        return [
            OrderItem(
                item_id=r["item_id"],
                product_id=r["product_id"],
                product_name=r["product_name"],
                quantity=r["quantity"],
                unit_price=Decimal(r["unit_price"]),
            )
            for r in rows
        ]

    def update_status(
        self,
        order_id: str,
        status: OrderStatus,
        conn: Optional[sqlite3.Connection] = None,
    ) -> bool:
        """Update an order's status.

        Args:
            order_id: The order identifier.
            status: New status value.
            conn: Optional existing connection (for transaction support).

        Returns:
            True if the order was found and updated.
        """
        sql = "UPDATE orders SET status = ?, updated_at = datetime('now') WHERE order_id = ?"
        params = (status.value, order_id)

        if conn is not None:
            cursor = conn.execute(sql, params)
            return cursor.rowcount > 0
        else:
            with self._get_connection() as c:
                cursor = c.execute(sql, params)
                c.commit()
                return cursor.rowcount > 0

    def list_orders_by_user(
        self, user_id: str, limit: int = 50, offset: int = 0
    ) -> list[Order]:
        """List orders for a given user with pagination.

        Args:
            user_id: The user identifier.
            limit: Maximum number of orders to return.
            offset: Number of orders to skip.

        Returns:
            List of orders for the user.
        """
        sql = """
            SELECT * FROM orders
            WHERE user_id = ?
            ORDER BY created_at DESC
            LIMIT ? OFFSET ?
        """
        with self._get_connection() as conn:
            rows = conn.execute(sql, (user_id, limit, offset)).fetchall()
            result = []
            for row in rows:
                items = self._get_order_items(conn, row["order_id"])
                result.append(self._row_to_order(row, items))
            return result

    def count_orders_by_user(self, user_id: str) -> int:
        """Count total orders for a user.

        Args:
            user_id: The user identifier.

        Returns:
            Number of orders.
        """
        sql = "SELECT COUNT(*) as cnt FROM orders WHERE user_id = ?"
        with self._get_connection() as conn:
            row = conn.execute(sql, (user_id,)).fetchone()
            return row["cnt"] if row else 0

    def _row_to_order(self, row: sqlite3.Row, items: list[OrderItem]) -> Order:
        """Convert a database row to an Order model.

        Args:
            row: Database row.
            items: Associated order items.

        Returns:
            Order instance.
        """
        from datetime import datetime

        return Order(
            order_id=row["order_id"],
            user_id=row["user_id"],
            items=items,
            status=OrderStatus(row["status"]),
            total_amount=Decimal(row["total_amount"]),
            shipping_address=row["shipping_address"],
            notes=row["notes"],
        )
