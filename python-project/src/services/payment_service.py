"""Payment service - handles payment processing and refunds.

All monetary calculations use Decimal. Refund operations include
idempotency checks to prevent double refunds.
"""

from __future__ import annotations

import sqlite3
from contextlib import contextmanager
from decimal import Decimal
from typing import Generator, Optional

from src.dao.order_dao import OrderDAO
from src.dao.payment_dao import PaymentDAO
from src.dao.user_dao import UserDAO
from src.models import (
    OrderStatus,
    Payment,
    PaymentStatus,
    RefundRequest,
    RefundStatus,
)
from src.utils.helpers import generate_id, utc_now
from src.utils.logger import get_logger

logger = get_logger(__name__)


class PaymentServiceError(Exception):
    """Base exception for payment service errors."""
    pass


class PaymentNotFoundError(PaymentServiceError):
    """Raised when a payment cannot be found."""
    pass


class DuplicatePaymentError(PaymentServiceError):
    """Raised when a duplicate payment is detected."""
    pass


class RefundAlreadyProcessedError(PaymentServiceError):
    """Raised when a refund has already been processed."""
    pass


class PaymentService:
    """Service for processing payments and refunds."""

    def __init__(
        self,
        payment_dao: PaymentDAO,
        order_dao: OrderDAO,
        user_dao: UserDAO,
        db_path: str = "ecommerce.db",
    ) -> None:
        self._payment_dao = payment_dao
        self._order_dao = order_dao
        self._user_dao = user_dao
        self._db_path = db_path

    @contextmanager
    def _transaction(self) -> Generator[sqlite3.Connection, None, None]:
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

    async def process_payment(
        self,
        order_id: str,
        amount: Decimal,
        payment_method: str = "credit_card",
    ) -> Payment:
        """Process a payment for an order.

        Validates the order, checks for duplicate payments, deducts from
        user balance, and creates the payment record within a transaction.

        Args:
            order_id: The order to pay for.
            amount: Payment amount (must use Decimal, not float).
            payment_method: Payment method identifier.

        Returns:
            The created Payment record.

        Raises:
            PaymentServiceError: If order not found or payment fails.
            DuplicatePaymentError: If order already has a completed payment.
        """
        order = self._order_dao.get_order(order_id)
        if order is None:
            raise PaymentServiceError(f"Order not found: {order_id}")

        # Check for existing payment (idempotency)
        existing = self._payment_dao.get_payment_by_order(order_id)
        if existing is not None and existing.status == PaymentStatus.COMPLETED:
            raise DuplicatePaymentError(
                f"Order {order_id} already has a completed payment"
            )

        if amount != order.total_amount:
            raise PaymentServiceError(
                f"Payment amount {amount} does not match order total {order.total_amount}"
            )

        payment = Payment(
            payment_id=generate_id("pay"),
            order_id=order_id,
            amount=amount,
            status=PaymentStatus.PROCESSING,
            payment_method=payment_method,
            created_at=utc_now(),
        )

        with self._transaction() as conn:
            # Deduct from user balance
            success = self._user_dao.deduct_balance(
                order.user_id, amount, conn=conn
            )
            if not success:
                raise PaymentServiceError("Insufficient balance for payment")

            # Create payment record
            self._payment_dao.create_payment(payment, conn=conn)
            self._payment_dao.update_payment_status(
                payment.payment_id, PaymentStatus.COMPLETED, conn=conn
            )
            # Update order status
            self._order_dao.update_status(
                order_id, OrderStatus.PAID, conn=conn
            )

        payment.status = PaymentStatus.COMPLETED
        logger.info(
            "Payment processed",
            extra={"payment_id": payment.payment_id, "order_id": order_id},
        )
        return payment

    async def refund_payment(self, payment_id: str, reason: str = "") -> RefundRequest:
        """Refund a completed payment.

        Checks idempotency (prevents double refund), then processes the
        refund within a transaction.

        Args:
            payment_id: The payment to refund.
            reason: Reason for the refund.

        Returns:
            The created RefundRequest.

        Raises:
            PaymentNotFoundError: If payment not found.
            RefundAlreadyProcessedError: If refund already exists.
            PaymentServiceError: If payment is not refundable.
        """
        payment = self._payment_dao.get_payment(payment_id)
        if payment is None:
            raise PaymentNotFoundError(f"Payment not found: {payment_id}")

        if not payment.is_refundable():
            raise PaymentServiceError(
                f"Payment {payment_id} is not refundable (status: {payment.status.value})"
            )

        # Idempotency check: prevent double refund
        existing_refund = self._payment_dao.get_refund_by_order(payment.order_id)
        if existing_refund is not None and existing_refund.status in (
            RefundStatus.PROCESSING,
            RefundStatus.COMPLETED,
        ):
            raise RefundAlreadyProcessedError(
                f"Refund already exists for order {payment.order_id}"
            )

        refund = RefundRequest(
            refund_id=generate_id("ref"),
            order_id=payment.order_id,
            payment_id=payment_id,
            amount=payment.amount,
            reason=reason,
            status=RefundStatus.PROCESSING,
            created_at=utc_now(),
        )

        with self._transaction() as conn:
            self._payment_dao.create_refund(refund, conn=conn)
            self._payment_dao.update_payment_status(
                payment_id, PaymentStatus.REFUNDED, conn=conn
            )
            self._order_dao.update_status(
                payment.order_id, OrderStatus.REFUNDED, conn=conn
            )
            # Credit back to user
            order = self._order_dao.get_order(payment.order_id)
            if order is not None:
                self._user_dao.credit_balance(
                    order.user_id, payment.amount, conn=conn
                )
            self._payment_dao.update_refund_status(
                refund.refund_id, RefundStatus.COMPLETED, conn=conn
            )

        refund.status = RefundStatus.COMPLETED
        logger.info(
            "Refund processed",
            extra={"refund_id": refund.refund_id, "payment_id": payment_id},
        )
        return refund

    async def get_payment(self, payment_id: str) -> Payment:
        """Retrieve a payment by ID.

        Args:
            payment_id: The payment identifier.

        Returns:
            The payment.

        Raises:
            PaymentNotFoundError: If payment not found.
        """
        payment = self._payment_dao.get_payment(payment_id)
        if payment is None:
            raise PaymentNotFoundError(f"Payment not found: {payment_id}")
        return payment

    async def get_payment_by_order(self, order_id: str) -> Optional[Payment]:
        """Retrieve the payment for a specific order.

        Args:
            order_id: The order identifier.

        Returns:
            Payment if found, None otherwise.
        """
        return self._payment_dao.get_payment_by_order(order_id)
