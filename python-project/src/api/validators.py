"""Input validation for API requests.

Centralizes validation logic to ensure all user inputs are checked
before reaching the service layer.
"""

from __future__ import annotations

from decimal import Decimal, InvalidOperation
from typing import Any, Optional

from src.utils.helpers import validate_email


class ValidationError(Exception):
    """Raised when input validation fails."""

    def __init__(self, field: str, message: str) -> None:
        self.field = field
        self.message = message
        super().__init__(f"{field}: {message}")


class RequestValidator:
    """Validates incoming API request data."""

    @staticmethod
    def validate_create_order(data: dict[str, Any]) -> dict[str, Any]:
        """Validate order creation request data.

        Args:
            data: Request payload.

        Returns:
            Validated and cleaned data.

        Raises:
            ValidationError: If validation fails.
        """
        if not data:
            raise ValidationError("body", "Request body is required")

        user_id = data.get("user_id")
        if not user_id or not isinstance(user_id, str):
            raise ValidationError("user_id", "Valid user_id is required")

        items = data.get("items")
        if not items or not isinstance(items, list):
            raise ValidationError("items", "At least one item is required")

        validated_items = []
        for i, item in enumerate(items):
            if not isinstance(item, dict):
                raise ValidationError(f"items[{i}]", "Item must be an object")

            product_id = item.get("product_id")
            if not product_id or not isinstance(product_id, str):
                raise ValidationError(f"items[{i}].product_id", "Valid product_id is required")

            product_name = item.get("product_name", "")
            if not product_name:
                raise ValidationError(f"items[{i}].product_name", "Product name is required")

            quantity = item.get("quantity")
            if not isinstance(quantity, int) or quantity <= 0:
                raise ValidationError(f"items[{i}].quantity", "Quantity must be a positive integer")

            try:
                unit_price = Decimal(str(item.get("unit_price", "0")))
            except (InvalidOperation, ValueError):
                raise ValidationError(f"items[{i}].unit_price", "Invalid price format")

            if unit_price <= Decimal("0"):
                raise ValidationError(f"items[{i}].unit_price", "Price must be positive")

            validated_items.append({
                "product_id": product_id,
                "product_name": product_name,
                "quantity": quantity,
                "unit_price": unit_price,
            })

        return {
            "user_id": user_id,
            "items": validated_items,
            "shipping_address": data.get("shipping_address"),
            "notes": data.get("notes"),
        }

    @staticmethod
    def validate_payment(data: dict[str, Any]) -> dict[str, Any]:
        """Validate payment request data.

        Args:
            data: Request payload.

        Returns:
            Validated and cleaned data.

        Raises:
            ValidationError: If validation fails.
        """
        if not data:
            raise ValidationError("body", "Request body is required")

        order_id = data.get("order_id")
        if not order_id or not isinstance(order_id, str):
            raise ValidationError("order_id", "Valid order_id is required")

        try:
            amount = Decimal(str(data.get("amount", "0")))
        except (InvalidOperation, ValueError):
            raise ValidationError("amount", "Invalid amount format")

        if amount <= Decimal("0"):
            raise ValidationError("amount", "Amount must be positive")

        payment_method = data.get("payment_method", "credit_card")
        allowed_methods = {"credit_card", "debit_card", "wallet", "bank_transfer"}
        if payment_method not in allowed_methods:
            raise ValidationError(
                "payment_method",
                f"Must be one of: {', '.join(sorted(allowed_methods))}",
            )

        return {
            "order_id": order_id,
            "amount": amount,
            "payment_method": payment_method,
        }

    @staticmethod
    def validate_register(data: dict[str, Any]) -> dict[str, Any]:
        """Validate user registration request data.

        Args:
            data: Request payload.

        Returns:
            Validated and cleaned data.

        Raises:
            ValidationError: If validation fails.
        """
        if not data:
            raise ValidationError("body", "Request body is required")

        username = data.get("username", "").strip()
        if not username or len(username) < 2:
            raise ValidationError("username", "Username must be at least 2 characters")
        if len(username) > 50:
            raise ValidationError("username", "Username must be at most 50 characters")

        email = data.get("email", "").strip()
        if not validate_email(email):
            raise ValidationError("email", "Invalid email format")

        password = data.get("password", "")
        if len(password) < 8:
            raise ValidationError("password", "Password must be at least 8 characters")
        if len(password) > 128:
            raise ValidationError("password", "Password must be at most 128 characters")

        return {
            "username": username,
            "email": email,
            "password": password,
        }

    @staticmethod
    def validate_refund(data: dict[str, Any]) -> dict[str, Any]:
        """Validate refund request data.

        Args:
            data: Request payload.

        Returns:
            Validated and cleaned data.

        Raises:
            ValidationError: If validation fails.
        """
        if not data:
            raise ValidationError("body", "Request body is required")

        order_id = data.get("order_id")
        if not order_id or not isinstance(order_id, str):
            raise ValidationError("order_id", "Valid order_id is required")

        reason = data.get("reason", "").strip()
        if not reason:
            raise ValidationError("reason", "Refund reason is required")
        if len(reason) > 500:
            raise ValidationError("reason", "Reason must be at most 500 characters")

        return {
            "order_id": order_id,
            "reason": reason,
        }

    @staticmethod
    def validate_pagination(params: dict[str, Any]) -> dict[str, int]:
        """Validate pagination parameters.

        Args:
            params: Query parameters.

        Returns:
            Validated page and page_size.
        """
        try:
            page = int(params.get("page", 1))
        except (ValueError, TypeError):
            page = 1
        if page < 1:
            page = 1

        try:
            page_size = int(params.get("page_size", 20))
        except (ValueError, TypeError):
            page_size = 20
        if page_size < 1:
            page_size = 1
        if page_size > 100:
            page_size = 100

        return {"page": page, "page_size": page_size}
