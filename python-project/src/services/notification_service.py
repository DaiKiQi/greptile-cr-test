"""Notification service - sends notifications via email and webhooks.

All external HTTP calls include explicit timeouts. Failures are logged
and retried according to the configured retry policy.
"""

from __future__ import annotations

import json
from typing import Any, Optional

import httpx

from src.utils.config import get_config
from src.utils.logger import get_logger

logger = get_logger(__name__)


class NotificationError(Exception):
    """Base exception for notification errors."""
    pass


class NotificationService:
    """Service for sending notifications to users and systems."""

    def __init__(self) -> None:
        self._config = get_config()

    async def send_order_confirmation(
        self, email: str, order_id: str, total: str
    ) -> bool:
        """Send an order confirmation notification.

        Args:
            email: Recipient email address.
            order_id: The order identifier.
            total: Order total as string.

        Returns:
            True if notification was sent successfully.
        """
        payload = {
            "type": "order_confirmation",
            "to": email,
            "data": {
                "order_id": order_id,
                "total": total,
            },
        }
        return await self._send_webhook(payload)

    async def send_refund_notification(
        self, email: str, order_id: str, amount: str
    ) -> bool:
        """Send a refund completion notification.

        Args:
            email: Recipient email address.
            order_id: The order identifier.
            amount: Refund amount as string.

        Returns:
            True if notification was sent successfully.
        """
        payload = {
            "type": "refund_completed",
            "to": email,
            "data": {
                "order_id": order_id,
                "refund_amount": amount,
            },
        }
        return await self._send_webhook(payload)

    async def send_payment_failed_alert(
        self, email: str, order_id: str, reason: str
    ) -> bool:
        """Send a payment failure alert.

        Args:
            email: Recipient email address.
            order_id: The order identifier.
            reason: Failure reason.

        Returns:
            True if notification was sent successfully.
        """
        payload = {
            "type": "payment_failed",
            "to": email,
            "data": {
                "order_id": order_id,
                "reason": reason,
            },
        }
        return await self._send_webhook(payload)

    async def _send_webhook(self, payload: dict[str, Any]) -> bool:
        """Send a notification via webhook with timeout and retries.

        Args:
            payload: The notification payload.

        Returns:
            True if the webhook call succeeded.
        """
        webhook_url = self._config.notification.webhook_url
        if not webhook_url:
            logger.warning("Webhook URL not configured, skipping notification")
            return False

        timeout_seconds = self._config.notification.request_timeout
        max_retries = self._config.notification.max_retries

        for attempt in range(1, max_retries + 1):
            try:
                async with httpx.AsyncClient() as client:
                    response = await client.post(
                        webhook_url,
                        json=payload,
                        timeout=timeout_seconds,
                        headers={"Content-Type": "application/json"},
                    )
                    response.raise_for_status()
                    logger.info(
                        "Notification sent",
                        extra={"type": payload.get("type"), "attempt": attempt},
                    )
                    return True
            except httpx.TimeoutException:
                logger.warning(
                    "Webhook request timed out",
                    extra={"attempt": attempt, "timeout": timeout_seconds},
                )
            except httpx.HTTPStatusError as exc:
                logger.error(
                    "Webhook returned error status",
                    extra={
                        "status_code": exc.response.status_code,
                        "attempt": attempt,
                    },
                )
            except httpx.RequestError as exc:
                logger.error(
                    "Webhook request failed",
                    extra={"error": str(exc), "attempt": attempt},
                )

            if attempt < max_retries:
                logger.info(
                    "Retrying webhook",
                    extra={"attempt": attempt, "max_retries": max_retries},
                )

        logger.error(
            "All webhook retry attempts exhausted",
            extra={"type": payload.get("type")},
        )
        return False

    async def send_admin_alert(self, subject: str, message: str) -> bool:
        """Send an alert to admin via webhook.

        Args:
            subject: Alert subject.
            message: Alert message body.

        Returns:
            True if sent successfully.
        """
        payload = {
            "type": "admin_alert",
            "to": "admin",
            "data": {
                "subject": subject,
                "message": message,
            },
        }
        return await self._send_webhook(payload)
