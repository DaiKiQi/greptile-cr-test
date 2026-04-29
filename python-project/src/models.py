"""Data models for the e-commerce order management system.

All monetary values use Decimal to avoid floating-point precision issues.
"""

from __future__ import annotations

import uuid
from dataclasses import dataclass, field
from datetime import datetime
from decimal import Decimal
from enum import Enum
from typing import Optional


class OrderStatus(str, Enum):
    """Order lifecycle states."""

    PENDING = "pending"
    CONFIRMED = "confirmed"
    PAID = "paid"
    SHIPPED = "shipped"
    DELIVERED = "delivered"
    CANCELLED = "cancelled"
    REFUNDED = "refunded"


class PaymentStatus(str, Enum):
    """Payment processing states."""

    PENDING = "pending"
    PROCESSING = "processing"
    COMPLETED = "completed"
    FAILED = "failed"
    REFUNDED = "refunded"


class RefundStatus(str, Enum):
    """Refund request states."""

    PENDING = "pending"
    APPROVED = "approved"
    PROCESSING = "processing"
    COMPLETED = "completed"
    REJECTED = "rejected"


class UserRole(str, Enum):
    """User role enumeration."""

    CUSTOMER = "customer"
    ADMIN = "admin"
    SUPPORT = "support"


@dataclass
class OrderItem:
    """A single item within an order."""

    product_id: str
    product_name: str
    quantity: int
    unit_price: Decimal
    item_id: str = field(default_factory=lambda: str(uuid.uuid4()))

    @property
    def subtotal(self) -> Decimal:
        return self.unit_price * self.quantity

    def validate(self) -> None:
        if self.quantity <= 0:
            raise ValueError(f"Quantity must be positive, got {self.quantity}")
        if self.unit_price < Decimal("0"):
            raise ValueError(f"Unit price must be non-negative, got {self.unit_price}")
        if not self.product_id:
            raise ValueError("Product ID is required")


@dataclass
class Order:
    """Represents a customer order."""

    order_id: str
    user_id: str
    items: list[OrderItem]
    status: OrderStatus = OrderStatus.PENDING
    total_amount: Decimal = Decimal("0")
    created_at: datetime = field(default_factory=datetime.utcnow)
    updated_at: datetime = field(default_factory=datetime.utcnow)
    shipping_address: Optional[str] = None
    notes: Optional[str] = None

    def calculate_total(self) -> Decimal:
        self.total_amount = sum(
            (item.subtotal for item in self.items), Decimal("0")
        )
        return self.total_amount

    def can_cancel(self) -> bool:
        return self.status in (OrderStatus.PENDING, OrderStatus.CONFIRMED)

    def can_refund(self) -> bool:
        return self.status in (OrderStatus.PAID, OrderStatus.DELIVERED)


@dataclass
class Payment:
    """Represents a payment transaction."""

    payment_id: str
    order_id: str
    amount: Decimal
    status: PaymentStatus = PaymentStatus.PENDING
    payment_method: str = "credit_card"
    transaction_ref: Optional[str] = None
    created_at: datetime = field(default_factory=datetime.utcnow)
    completed_at: Optional[datetime] = None
    refunded_at: Optional[datetime] = None

    def is_refundable(self) -> bool:
        return self.status == PaymentStatus.COMPLETED


@dataclass
class RefundRequest:
    """Represents a refund request."""

    refund_id: str
    order_id: str
    payment_id: str
    amount: Decimal
    reason: str
    status: RefundStatus = RefundStatus.PENDING
    created_at: datetime = field(default_factory=datetime.utcnow)
    processed_at: Optional[datetime] = None
    processor_id: Optional[str] = None


@dataclass
class User:
    """Represents a system user."""

    user_id: str
    username: str
    email: str
    password_hash: str
    role: UserRole = UserRole.CUSTOMER
    is_active: bool = True
    created_at: datetime = field(default_factory=datetime.utcnow)
    last_login: Optional[datetime] = None
    balance: Decimal = Decimal("0")

    def has_sufficient_balance(self, amount: Decimal) -> bool:
        return self.balance >= amount


@dataclass
class AuthToken:
    """Represents an authentication token."""

    token: str
    user_id: str
    expires_at: datetime
    created_at: datetime = field(default_factory=datetime.utcnow)

    def is_expired(self) -> bool:
        return datetime.utcnow() > self.expires_at
