"""Structured logging setup for the application.

Provides consistent log formatting and level management across all modules.
"""

from __future__ import annotations

import logging
import sys
from typing import Any


_LOG_FORMAT = "%(asctime)s [%(levelname)s] %(name)s: %(message)s"
_DATE_FORMAT = "%Y-%m-%d %H:%M:%S"

_configured = False


def setup_logging(level: str = "INFO") -> None:
    """Configure application-wide logging.

    Args:
        level: Log level string (DEBUG, INFO, WARNING, ERROR, CRITICAL).
    """
    global _configured
    if _configured:
        return

    numeric_level = getattr(logging, level.upper(), logging.INFO)
    handler = logging.StreamHandler(sys.stdout)
    handler.setFormatter(logging.Formatter(_LOG_FORMAT, datefmt=_DATE_FORMAT))

    root_logger = logging.getLogger()
    root_logger.setLevel(numeric_level)
    root_logger.addHandler(handler)

    _configured = True


def get_logger(name: str) -> logging.Logger:
    """Get a named logger instance.

    Args:
        name: Logger name, typically __name__ of the calling module.

    Returns:
        Configured logger instance.
    """
    setup_logging()
    return logging.getLogger(name)


def log_with_context(
    logger: logging.Logger,
    level: str,
    message: str,
    **context: Any,
) -> None:
    """Log a message with structured context fields.

    Args:
        logger: Logger instance.
        level: Log level string.
        message: Log message.
        **context: Additional context key-value pairs.
    """
    context_str = " ".join(f"{k}={v}" for k, v in context.items())
    full_message = f"{message} | {context_str}" if context_str else message
    numeric_level = getattr(logging, level.upper(), logging.INFO)
    logger.log(numeric_level, full_message)
