"""API route definitions for the order management system.

All endpoints that access user data require authentication via @require_auth.
Input validation is performed before reaching the service layer.
"""

from __future__ import annotations

from typing import Any

from src.api.auth import require_auth, require_role
from src.api.validators import RequestValidator, ValidationError
from src.services.order_service import OrderService, OrderServiceError
from src.services.payment_service import PaymentService, PaymentServiceError
from src.services.refund_service import RefundService, RefundServiceError
from src.services.user_service import UserService, UserServiceError
from src.utils.logger import get_logger

logger = get_logger(__name__)


# Service instances, initialized during app startup
_order_service: OrderService | None = None
_payment_service: PaymentService | None = None
_refund_service: RefundService | None = None
_user_service: UserService | None = None


def init_routes(
    order_service: OrderService,
    payment_service: PaymentService,
    refund_service: RefundService,
    user_service: UserService,
) -> None:
    """Initialize route handlers with service dependencies.

    Args:
        order_service: Order service instance.
        payment_service: Payment service instance.
        refund_service: Refund service instance.
        user_service: User service instance.
    """
    global _order_service, _payment_service, _refund_service, _user_service
    _order_service = order_service
    _payment_service = payment_service
    _refund_service = refund_service
    _user_service = user_service


# --- Order endpoints ---


@require_auth
async def create_order(request: Any, user: Any = None) -> tuple[dict, int]:
    """POST /api/orders - Create a new order.

    Requires authentication. Validates input before processing.
    """
    try:
        data = RequestValidator.validate_create_order(request.json)
    except ValidationError as exc:
        return {"error": exc.message, "field": exc.field}, 400

    try:
        order = await _order_service.create_order(
            user_id=user.user_id,
            items=data["items"],
            shipping_address=data.get("shipping_address"),
            notes=data.get("notes"),
        )
        return {
            "order_id": order.order_id,
            "status": order.status.value,
            "total_amount": str(order.total_amount),
        }, 201
    except OrderServiceError as exc:
        logger.error("Order creation failed", extra={"error": str(exc)})
        return {"error": str(exc)}, 400


@require_auth
async def get_order(request: Any, user: Any = None) -> tuple[dict, int]:
    """GET /api/orders/{order_id} - Retrieve an order.

    Requires authentication. Users can only view their own orders.
    """
    order_id = request.path_params.get("order_id")
    try:
        order = await _order_service.get_order(order_id)
        if order.user_id != user.user_id and user.role.value != "admin":
            return {"error": "Access denied"}, 403
        return {
            "order_id": order.order_id,
            "user_id": order.user_id,
            "status": order.status.value,
            "total_amount": str(order.total_amount),
            "items": [
                {
                    "product_id": item.product_id,
                    "product_name": item.product_name,
                    "quantity": item.quantity,
                    "unit_price": str(item.unit_price),
                }
                for item in order.items
            ],
        }, 200
    except OrderServiceError as exc:
        return {"error": str(exc)}, 404


@require_auth
async def cancel_order(request: Any, user: Any = None) -> tuple[dict, int]:
    """POST /api/orders/{order_id}/cancel - Cancel an order.

    Requires authentication. Users can only cancel their own orders.
    """
    order_id = request.path_params.get("order_id")
    try:
        order = await _order_service.cancel_order(order_id, user.user_id)
        return {"order_id": order.order_id, "status": order.status.value}, 200
    except OrderServiceError as exc:
        return {"error": str(exc)}, 400


@require_auth
async def list_orders(request: Any, user: Any = None) -> tuple[dict, int]:
    """GET /api/orders - List authenticated user's orders.

    Requires authentication. Supports pagination via query params.
    """
    pagination = RequestValidator.validate_pagination(request.query_params)
    result = await _order_service.list_user_orders(
        user_id=user.user_id,
        page=pagination["page"],
        page_size=pagination["page_size"],
    )
    return {
        "orders": [
            {
                "order_id": o.order_id,
                "status": o.status.value,
                "total_amount": str(o.total_amount),
            }
            for o in result["orders"]
        ],
        "page": result["page"],
        "total": result["total"],
        "total_pages": result["total_pages"],
    }, 200


# --- Payment endpoints ---


@require_auth
async def process_payment(request: Any, user: Any = None) -> tuple[dict, int]:
    """POST /api/payments - Process a payment.

    Requires authentication. Validates input before processing.
    """
    try:
        data = RequestValidator.validate_payment(request.json)
    except ValidationError as exc:
        return {"error": exc.message, "field": exc.field}, 400

    try:
        payment = await _payment_service.process_payment(
            order_id=data["order_id"],
            amount=data["amount"],
            payment_method=data["payment_method"],
        )
        return {
            "payment_id": payment.payment_id,
            "status": payment.status.value,
            "amount": str(payment.amount),
        }, 201
    except PaymentServiceError as exc:
        return {"error": str(exc)}, 400


# --- Refund endpoints ---


@require_auth
async def request_refund(request: Any, user: Any = None) -> tuple[dict, int]:
    """POST /api/refunds - Request a refund.

    Requires authentication. Validates input before processing.
    """
    try:
        data = RequestValidator.validate_refund(request.json)
    except ValidationError as exc:
        return {"error": exc.message, "field": exc.field}, 400

    try:
        refund = await _refund_service.process_refund(
            order_id=data["order_id"],
            reason=data["reason"],
        )
        return {
            "refund_id": refund.refund_id,
            "status": refund.status.value,
            "amount": str(refund.amount),
        }, 201
    except RefundServiceError as exc:
        return {"error": str(exc)}, 400


# --- User endpoints ---


async def register(request: Any) -> tuple[dict, int]:
    """POST /api/register - Register a new user.

    This is a public endpoint (no auth required for registration).
    """
    try:
        data = RequestValidator.validate_register(request.json)
    except ValidationError as exc:
        return {"error": exc.message, "field": exc.field}, 400

    try:
        user = await _user_service.create_user(
            username=data["username"],
            email=data["email"],
            password=data["password"],
        )
        return {"user_id": user.user_id, "username": user.username}, 201
    except UserServiceError as exc:
        return {"error": str(exc)}, 400


async def login(request: Any) -> tuple[dict, int]:
    """POST /api/login - Authenticate and get a token.

    This is a public endpoint.
    """
    data = request.json or {}
    email = data.get("email", "")
    password = data.get("password", "")

    if not email or not password:
        return {"error": "Email and password are required"}, 400

    try:
        token = await _user_service.authenticate(email, password)
        return {"token": token.token, "expires_at": token.expires_at.isoformat()}, 200
    except UserServiceError as exc:
        return {"error": str(exc)}, 401


@require_auth
async def get_profile(request: Any, user: Any = None) -> tuple[dict, int]:
    """GET /api/profile - Get authenticated user's profile.

    Requires authentication.
    """
    return {
        "user_id": user.user_id,
        "username": user.username,
        "email": user.email,
        "role": user.role.value,
        "balance": str(user.balance),
    }, 200


# --- Admin endpoints ---


@require_auth
@require_role("admin")
async def admin_list_orders(request: Any, user: Any = None) -> tuple[dict, int]:
    """GET /api/admin/orders - Admin endpoint to list all orders.

    Requires authentication and admin role.
    """
    # Admin can list any user's orders
    target_user_id = request.query_params.get("user_id")
    if not target_user_id:
        return {"error": "user_id query parameter is required"}, 400

    pagination = RequestValidator.validate_pagination(request.query_params)
    result = await _order_service.list_user_orders(
        user_id=target_user_id,
        page=pagination["page"],
        page_size=pagination["page_size"],
    )
    return {
        "orders": [
            {
                "order_id": o.order_id,
                "status": o.status.value,
                "total_amount": str(o.total_amount),
            }
            for o in result["orders"]
        ],
        "total": result["total"],
    }, 200
