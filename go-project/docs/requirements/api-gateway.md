# API Gateway Service Requirements

## Overview

The API Gateway service provides centralized authentication, authorization,
rate limiting, and request routing for the e-commerce platform.

## Functional Requirements

### Authentication (FR-001)
- Support token-based authentication via Authorization header
- Tokens must be generated using cryptographically secure random bytes
- Tokens expire after a configurable TTL (default 24 hours)
- Expired tokens must be rejected and cleaned up

### Authorization (FR-002)
- Role-based access control with admin, editor, and viewer roles
- Admin: full access to all resources
- Editor: read/write access to orders and payments
- Viewer: read-only access to orders and payments
- User management restricted to admin role

### Order Management (FR-003)
- Create orders with multiple items
- All order mutations must use database transactions
- Support order cancellation for pending/confirmed orders only
- Maintain audit log for all order state changes

### Payment Processing (FR-004)
- Integrate with external payment gateway
- All gateway calls must use context-based timeouts
- Amount handling in integer cents (no floating point)
- Support payment and refund operations

### Rate Limiting (FR-005)
- Token-bucket algorithm for request rate limiting
- Configurable RPS and burst parameters
- Return 429 with Retry-After header when exceeded

## Non-Functional Requirements

### Security (NFR-001)
- No hardcoded credentials in source code
- All sensitive data read from environment variables
- Password hashing for stored credentials
- No sensitive data in log output

### Reliability (NFR-002)
- Graceful shutdown on SIGTERM/SIGINT
- Database connection pooling with limits
- Proper error wrapping for debugging

### Concurrency (NFR-003)
- Thread-safe cache and rate limiter implementations
- Proper mutex usage for shared state
- All goroutines must have cancellation mechanisms
