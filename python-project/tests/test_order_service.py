"""Unit tests for order service.

Tests cover order creation, cancellation, and retrieval flows.
"""

from __future__ import annotations

import pytest
from decimal import Decimal
from unittest.mock import AsyncMock, MagicMock, patch

from src.models import Order, OrderItem, OrderStatus, User, UserRole
from src.services.order_service import (
    OrderService,
    OrderNotFoundError,
    OrderServiceError,
    InvalidOrderStateError,
)


@pytest.fixture
def mock_order_dao():
    dao = MagicMock()
    return dao


@pytest.fixture
def mock_payment_dao():
    dao = MagicMock()
    return dao


@pytest.fixture
def mock_user_dao():
    dao = MagicMock()
    return dao


@pytest.fixture
def order_service(mock_order_dao, mock_payment_dao, mock_user_dao):
    return OrderService(
        order_dao=mock_order_dao,
        payment_dao=mock_payment_dao,
        user_dao=mock_user_dao,
    )


@pytest.fixture
def sample_user():
    return User(
        user_id="usr_test123",
        username="testuser",
        email="test@example.com",
        password_hash="salt:hash",
        role=UserRole.CUSTOMER,
        balance=Decimal("1000.00"),
    )


@pytest.fixture
def sample_items():
    return [
        {
            "product_id": "prod_001",
            "product_name": "Widget A",
            "quantity": 2,
            "unit_price": "29.99",
        },
        {
            "product_id": "prod_002",
            "product_name": "Widget B",
            "quantity": 1,
            "unit_price": "49.99",
        },
    ]


class TestCreateOrder:
    """Tests for order creation."""

    @pytest.mark.asyncio
    async def test_create_order_success(
        self, order_service, mock_user_dao, sample_user, sample_items
    ):
        mock_user_dao.get_user.return_value = sample_user

        with patch.object(order_service, "_transaction") as mock_tx:
            mock_conn = MagicMock()
            mock_tx.return_value.__enter__ = MagicMock(return_value=mock_conn)
            mock_tx.return_value.__exit__ = MagicMock(return_value=False)

            order = await order_service.create_order(
                user_id="usr_test123",
                items=sample_items,
            )

        assert order.user_id == "usr_test123"
        assert order.status == OrderStatus.PENDING
        assert len(order.items) == 2
        assert order.total_amount == Decimal("109.97")

    @pytest.mark.asyncio
    async def test_create_order_user_not_found(self, order_service, mock_user_dao):
        mock_user_dao.get_user.return_value = None

        with pytest.raises(OrderServiceError, match="User not found"):
            await order_service.create_order(
                user_id="nonexistent",
                items=[{"product_id": "p1", "product_name": "X", "quantity": 1, "unit_price": "10"}],
            )

    @pytest.mark.asyncio
    async def test_create_order_empty_items(
        self, order_service, mock_user_dao, sample_user
    ):
        mock_user_dao.get_user.return_value = sample_user

        with pytest.raises(OrderServiceError, match="at least one item"):
            await order_service.create_order(user_id="usr_test123", items=[])


class TestCancelOrder:
    """Tests for order cancellation."""

    @pytest.mark.asyncio
    async def test_cancel_order_not_found(self, order_service, mock_order_dao):
        mock_order_dao.get_order.return_value = None

        with pytest.raises(OrderNotFoundError):
            await order_service.cancel_order("nonexistent", "usr_test123")

    @pytest.mark.asyncio
    async def test_cancel_order_wrong_user(self, order_service, mock_order_dao):
        order = Order(
            order_id="ord_123",
            user_id="usr_other",
            items=[],
            status=OrderStatus.PENDING,
        )
        mock_order_dao.get_order.return_value = order

        with pytest.raises(OrderServiceError, match="another user"):
            await order_service.cancel_order("ord_123", "usr_test123")

    @pytest.mark.asyncio
    async def test_cancel_order_invalid_state(self, order_service, mock_order_dao):
        order = Order(
            order_id="ord_123",
            user_id="usr_test123",
            items=[],
            status=OrderStatus.SHIPPED,
        )
        mock_order_dao.get_order.return_value = order

        with pytest.raises(InvalidOrderStateError):
            await order_service.cancel_order("ord_123", "usr_test123")


class TestGetOrder:
    """Tests for order retrieval."""

    @pytest.mark.asyncio
    async def test_get_order_success(self, order_service, mock_order_dao):
        expected = Order(
            order_id="ord_123",
            user_id="usr_test123",
            items=[],
            status=OrderStatus.PENDING,
        )
        mock_order_dao.get_order.return_value = expected

        order = await order_service.get_order("ord_123")
        assert order.order_id == "ord_123"

    @pytest.mark.asyncio
    async def test_get_order_not_found(self, order_service, mock_order_dao):
        mock_order_dao.get_order.return_value = None

        with pytest.raises(OrderNotFoundError):
            await order_service.get_order("nonexistent")
