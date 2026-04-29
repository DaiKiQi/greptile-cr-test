"""Payment data access operations.

All queries use parameterized binding. Money values stored as text (Decimal).
"""

from __future__ import annotations

import sqlite3
from contextlib import contextmanager
from decimal import Decimal
from typing import Generator, Optional

from src.models import Payment, PaymentStatus, RefundRequest, RefundStatus
from src.utils.logger import get_logger

logger = get_logger(__name__)


class PaymentDAO:
    """Data access object for payment and refund operations."""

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

    def create_payment(
        self, payment: Payment, conn: Optional[sqlite3.Connection] = None
    ) -> str:
        """Insert a new payment record.

        Args:
            payment: Payment to create.
            conn: Optional existing connection for transaction support.

        Returns:
            The payment ID.
        """
        sql = """
            INSERT INTO payments (payment_id, order_id, amount, status,
                                 payment_method, transaction_ref, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?)
        """
        params = (
            payment.payment_id,
            payment.order_id,
            str(payment.amount),
            payment.status.value,
            payment.payment_method,
            payment.transaction_ref,
            payment.created_at.isoformat(),
        )
        if conn is not None:
            conn.execute(sql, params)
        else:
            with self._get_connection() as c:
                c.execute(sql, params)
                c.commit()
        logger.info("Payment created", extra={"payment_id": payment.payment_id})
        return payment.payment_id

    def get_payment(self, payment_id: str) -> Optional[Payment]:
        """Fetch a payment by ID.

        Args:
            payment_id: The payment identifier.

        Returns:
            Payment if found, None otherwise.
        """
        sql = "SELECT * FROM payments WHERE payment_id = ?"
        with self._get_connection() as conn:
            row = conn.execute(sql, (payment_id,)).fetchone()
            if row is None:
                return None
            return self._row_to_payment(row)

    def get_payment_by_order(self, order_id: str) -> Optional[Payment]:
        """Fetch the payment associated with an order.

        Args:
            order_id: The order identifier.

        Returns:
            Payment if found, None otherwise.
        """
        sql = "SELECT * FROM payments WHERE order_id = ? ORDER BY created_at DESC LIMIT 1"
        with self._get_connection() as conn:
            row = conn.execute(sql, (order_id,)).fetchone()
            if row is None:
                return None
            return self._row_to_payment(row)

    def update_payment_status(
        self,
        payment_id: str,
        status: PaymentStatus,
        conn: Optional[sqlite3.Connection] = None,
    ) -> bool:
        """Update a payment's status.

        Args:
            payment_id: The payment identifier.
            status: New status value.
            conn: Optional existing connection for transaction support.

        Returns:
            True if updated successfully.
        """
        sql = "UPDATE payments SET status = ? WHERE payment_id = ?"
        params = (status.value, payment_id)
        if conn is not None:
            cursor = conn.execute(sql, params)
            return cursor.rowcount > 0
        else:
            with self._get_connection() as c:
                cursor = c.execute(sql, params)
                c.commit()
                return cursor.rowcount > 0

    def create_refund(
        self, refund: RefundRequest, conn: Optional[sqlite3.Connection] = None
    ) -> str:
        """Insert a new refund request.

        Args:
            refund: Refund request to create.
            conn: Optional existing connection for transaction support.

        Returns:
            The refund ID.
        """
        sql = """
            INSERT INTO refunds (refund_id, order_id, payment_id, amount,
                                reason, status, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?)
        """
        params = (
            refund.refund_id,
            refund.order_id,
            refund.payment_id,
            str(refund.amount),
            refund.reason,
            refund.status.value,
            refund.created_at.isoformat(),
        )
        if conn is not None:
            conn.execute(sql, params)
        else:
            with self._get_connection() as c:
                c.execute(sql, params)
                c.commit()
        logger.info("Refund request created", extra={"refund_id": refund.refund_id})
        return refund.refund_id

    def get_refund_by_order(self, order_id: str) -> Optional[RefundRequest]:
        """Fetch the refund request for an order.

        Args:
            order_id: The order identifier.

        Returns:
            RefundRequest if found, None otherwise.
        """
        sql = "SELECT * FROM refunds WHERE order_id = ? ORDER BY created_at DESC LIMIT 1"
        with self._get_connection() as conn:
            row = conn.execute(sql, (order_id,)).fetchone()
            if row is None:
                return None
            return self._row_to_refund(row)

    def update_refund_status(
        self,
        refund_id: str,
        status: RefundStatus,
        conn: Optional[sqlite3.Connection] = None,
    ) -> bool:
        """Update a refund request's status.

        Args:
            refund_id: The refund identifier.
            status: New status value.
            conn: Optional existing connection for transaction support.

        Returns:
            True if updated successfully.
        """
        sql = "UPDATE refunds SET status = ? WHERE refund_id = ?"
        params = (status.value, refund_id)
        if conn is not None:
            cursor = conn.execute(sql, params)
            return cursor.rowcount > 0
        else:
            with self._get_connection() as c:
                cursor = c.execute(sql, params)
                c.commit()
                return cursor.rowcount > 0

    def _row_to_payment(self, row: sqlite3.Row) -> Payment:
        return Payment(
            payment_id=row["payment_id"],
            order_id=row["order_id"],
            amount=Decimal(row["amount"]),
            status=PaymentStatus(row["status"]),
            payment_method=row["payment_method"],
            transaction_ref=row["transaction_ref"],
        )

    def _row_to_refund(self, row: sqlite3.Row) -> RefundRequest:
        return RefundRequest(
            refund_id=row["refund_id"],
            order_id=row["order_id"],
            payment_id=row["payment_id"],
            amount=Decimal(row["amount"]),
            reason=row["reason"],
            status=RefundStatus(row["status"]),
        )
