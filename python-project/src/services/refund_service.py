"""Refund service - handles refund processing and batch refunds.

Batch refund operations use explicit transactions to ensure atomicity
across multiple order/payment updates.
"""

from __future__ import annotations

import sqlite3
from contextlib import contextmanager
from decimal import Decimal
from typing import Generator

from src.dao.order_dao import OrderDAO
from src.dao.payment_dao import PaymentDAO
from src.dao.user_dao import UserDAO
from src.models import (
    OrderStatus,
    PaymentStatus,
    RefundRequest,
    RefundStatus,
)
from src.utils.helpers import generate_id, utc_now
from src.utils.logger import get_logger

logger = get_logger(__name__)


class RefundServiceError(Exception):
    """Base exception for refund service errors."""
    pass


class RefundService:
    """Service for managing refund operations."""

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

    async def process_refund(self, order_id: str, reason: str = "") -> RefundRequest:
        """Process a refund for a single order.

        Validates the order and payment state, then processes the refund
        within a single transaction.

        Args:
            order_id: The order to refund.
            reason: Reason for the refund.

        Returns:
            The created RefundRequest.

        Raises:
            RefundServiceError: If validation fails or refund cannot be processed.
        """
        order = self._order_dao.get_order(order_id)
        if order is None:
            raise RefundServiceError(f"Order not found: {order_id}")

        if not order.can_refund():
            raise RefundServiceError(
                f"Order {order_id} cannot be refunded (status: {order.status.value})"
            )

        payment = self._payment_dao.get_payment_by_order(order_id)
        if payment is None:
            raise RefundServiceError(f"No payment found for order: {order_id}")

        if payment.status != PaymentStatus.COMPLETED:
            raise RefundServiceError(
                f"Payment is not completed (status: {payment.status.value})"
            )

        # Check for existing refund
        existing = self._payment_dao.get_refund_by_order(order_id)
        if existing is not None and existing.status in (
            RefundStatus.PROCESSING,
            RefundStatus.COMPLETED,
        ):
            raise RefundServiceError(f"Refund already exists for order: {order_id}")

        refund = RefundRequest(
            refund_id=generate_id("ref"),
            order_id=order_id,
            payment_id=payment.payment_id,
            amount=payment.amount,
            reason=reason,
            status=RefundStatus.PROCESSING,
            created_at=utc_now(),
        )

        with self._transaction() as conn:
            self._payment_dao.create_refund(refund, conn=conn)
            self._payment_dao.update_payment_status(
                payment.payment_id, PaymentStatus.REFUNDED, conn=conn
            )
            self._order_dao.update_status(
                order_id, OrderStatus.REFUNDED, conn=conn
            )
            self._user_dao.credit_balance(
                order.user_id, payment.amount, conn=conn
            )
            self._payment_dao.update_refund_status(
                refund.refund_id, RefundStatus.COMPLETED, conn=conn
            )

        refund.status = RefundStatus.COMPLETED
        logger.info(
            "Refund processed for order",
            extra={"refund_id": refund.refund_id, "order_id": order_id},
        )
        return refund

    async def batch_refund(
        self, order_ids: list[str], reason: str = "batch refund"
    ) -> list[RefundRequest]:
        """Process refunds for multiple orders in a single transaction.

        All refunds are processed atomically: if any single refund fails,
        the entire batch is rolled back.

        Args:
            order_ids: List of order IDs to refund.
            reason: Reason for the batch refund.

        Returns:
            List of created RefundRequest objects.

        Raises:
            RefundServiceError: If validation fails for any order.
        """
        if not order_ids:
            raise RefundServiceError("No order IDs provided for batch refund")

        refunds: list[RefundRequest] = []

        with self._transaction() as conn:
            for order_id in order_ids:
                order = self._order_dao.get_order(order_id)
                if order is None:
                    raise RefundServiceError(f"Order not found: {order_id}")

                if not order.can_refund():
                    raise RefundServiceError(
                        f"Order {order_id} cannot be refunded "
                        f"(status: {order.status.value})"
                    )

                payment = self._payment_dao.get_payment_by_order(order_id)
                if payment is None:
                    raise RefundServiceError(
                        f"No payment found for order: {order_id}"
                    )

                refund = RefundRequest(
                    refund_id=generate_id("ref"),
                    order_id=order_id,
                    payment_id=payment.payment_id,
                    amount=payment.amount,
                    reason=reason,
                    status=RefundStatus.PROCESSING,
                    created_at=utc_now(),
                )

                # All DAO calls within the same transaction
                self._payment_dao.create_refund(refund, conn=conn)
                self._order_dao.update_status(
                    order_id, OrderStatus.REFUNDED, conn=conn
                )
                self._user_dao.credit_balance(
                    order.user_id, payment.amount, conn=conn
                )
                self._payment_dao.update_payment_status(
                    payment.payment_id, PaymentStatus.REFUNDED, conn=conn
                )
                self._payment_dao.update_refund_status(
                    refund.refund_id, RefundStatus.COMPLETED, conn=conn
                )

                refund.status = RefundStatus.COMPLETED
                refunds.append(refund)

        logger.info(
            "Batch refund completed",
            extra={"count": len(refunds), "order_ids": order_ids},
        )
        return refunds
