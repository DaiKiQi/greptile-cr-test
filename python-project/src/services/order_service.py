"""Order service - business logic for order management.

Handles order creation, cancellation, and retrieval with proper
transaction management and validation.
"""

from __future__ import annotations

import sqlite3
from contextlib import contextmanager
from decimal import Decimal
from typing import Generator, Optional

from src.dao.order_dao import OrderDAO
from src.dao.payment_dao import PaymentDAO
from src.dao.user_dao import UserDAO
from src.models import Order, OrderItem, OrderStatus
from src.utils.helpers import generate_id, utc_now
from src.utils.logger import get_logger

logger = get_logger(__name__)


class OrderServiceError(Exception):
    """Base exception for order service errors."""
    pass


class OrderNotFoundError(OrderServiceError):
    """Raised when an order cannot be found."""
    pass


class InvalidOrderStateError(OrderServiceError):
    """Raised when an operation is invalid for the current order state."""
    pass


class InsufficientBalanceError(OrderServiceError):
    """Raised when user balance is insufficient."""
    pass


class OrderService:
    """Service for managing customer orders."""

    def __init__(
        self,
        order_dao: OrderDAO,
        payment_dao: PaymentDAO,
        user_dao: UserDAO,
        db_path: str = "ecommerce.db",
    ) -> None:
        self._order_dao = order_dao
        self._payment_dao = payment_dao
        self._user_dao = user_dao
        self._db_path = db_path

    @contextmanager
    def _transaction(self) -> Generator[sqlite3.Connection, None, None]:
        """Create a transaction context manager.

        Yields:
            Connection with an active transaction.

        Raises:
            Exception: Re-raises any exception after rolling back.
        """
        conn = sqlite3.connect(self._db_path)
        conn.row_factory = sqlite3.Row
        try:
            conn.execute("BEGIN")
            yield conn
            conn.commit()
        except Exception:
            conn.rollback()
            raise
        finally:
            conn.close()

    async def create_order(
        self,
        user_id: str,
        items: list[dict],
        shipping_address: Optional[str] = None,
        notes: Optional[str] = None,
    ) -> Order:
        """Create a new order for a user.

        Validates the user exists, validates items, and creates the order
        within a transaction.

        Args:
            user_id: The user placing the order.
            items: List of item dicts with product_id, product_name, quantity, unit_price.
            shipping_address: Optional shipping address.
            notes: Optional order notes.

        Returns:
            The created Order.

        Raises:
            OrderServiceError: If user not found or validation fails.
        """
        user = self._user_dao.get_user(user_id)
        if user is None:
            raise OrderServiceError(f"User not found: {user_id}")

        if not items:
            raise OrderServiceError("Order must contain at least one item")

        order_items = []
        for item_data in items:
            order_item = OrderItem(
                product_id=item_data["product_id"],
                product_name=item_data["product_name"],
                quantity=item_data["quantity"],
                unit_price=Decimal(str(item_data["unit_price"])),
            )
            order_item.validate()
            order_items.append(order_item)

        order = Order(
            order_id=generate_id("ord"),
            user_id=user_id,
            items=order_items,
            status=OrderStatus.PENDING,
            shipping_address=shipping_address,
            notes=notes,
            created_at=utc_now(),
            updated_at=utc_now(),
        )
        order.calculate_total()

        with self._transaction() as conn:
            self._order_dao.create_order(order, conn=conn)

        logger.info(
            "Order created successfully",
            extra={"order_id": order.order_id, "user_id": user_id},
        )
        return order

    async def cancel_order(self, order_id: str, user_id: str) -> Order:
        """Cancel an existing order.

        Validates that the order exists, belongs to the user, and is in a
        cancellable state.

        Args:
            order_id: The order to cancel.
            user_id: The user requesting cancellation.

        Returns:
            The updated Order.

        Raises:
            OrderNotFoundError: If order not found.
            InvalidOrderStateError: If order cannot be cancelled.
        """
        order = self._order_dao.get_order(order_id)
        if order is None:
            raise OrderNotFoundError(f"Order not found: {order_id}")

        if order.user_id != user_id:
            raise OrderServiceError("Cannot cancel another user's order")

        if not order.can_cancel():
            raise InvalidOrderStateError(
                f"Cannot cancel order in state: {order.status.value}"
            )

        with self._transaction() as conn:
            self._order_dao.update_status(order_id, OrderStatus.CANCELLED, conn=conn)
            # If payment was already made, initiate refund
            payment = self._payment_dao.get_payment_by_order(order_id)
            if payment is not None and payment.is_refundable():
                self._user_dao.credit_balance(
                    order.user_id, payment.amount, conn=conn
                )

        order.status = OrderStatus.CANCELLED
        logger.info("Order cancelled", extra={"order_id": order_id})
        return order

    async def get_order(self, order_id: str) -> Order:
        """Retrieve an order by ID.

        Args:
            order_id: The order identifier.

        Returns:
            The order.

        Raises:
            OrderNotFoundError: If order not found.
        """
        order = self._order_dao.get_order(order_id)
        if order is None:
            raise OrderNotFoundError(f"Order not found: {order_id}")
        return order

    async def list_user_orders(
        self, user_id: str, page: int = 1, page_size: int = 20
    ) -> dict:
        """List orders for a user with pagination.

        Args:
            user_id: The user identifier.
            page: Page number (1-indexed).
            page_size: Items per page.

        Returns:
            Paginated result dict.
        """
        offset = (page - 1) * page_size
        orders = self._order_dao.list_orders_by_user(user_id, limit=page_size, offset=offset)
        total = self._order_dao.count_orders_by_user(user_id)
        total_pages = (total + page_size - 1) // page_size if total > 0 else 0

        return {
            "orders": orders,
            "page": page,
            "page_size": page_size,
            "total": total,
            "total_pages": total_pages,
        }

    async def confirm_order(self, order_id: str) -> Order:
        """Confirm a pending order.

        Args:
            order_id: The order to confirm.

        Returns:
            Updated order.

        Raises:
            OrderNotFoundError: If order not found.
            InvalidOrderStateError: If not in PENDING state.
        """
        order = self._order_dao.get_order(order_id)
        if order is None:
            raise OrderNotFoundError(f"Order not found: {order_id}")

        if order.status != OrderStatus.PENDING:
            raise InvalidOrderStateError(
                f"Can only confirm pending orders, current: {order.status.value}"
            )

        self._order_dao.update_status(order_id, OrderStatus.CONFIRMED)
        order.status = OrderStatus.CONFIRMED
        logger.info("Order confirmed", extra={"order_id": order_id})
        return order
