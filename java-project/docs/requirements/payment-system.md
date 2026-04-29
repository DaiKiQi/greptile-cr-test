# Payment System Requirements

## Overview

The payment system handles order creation, payment processing, and refund management
for an e-commerce platform.

## Functional Requirements

### FR-001: Order Management
- Users can create orders with one or more items
- Each item has a product ID, name, unit price, and quantity
- Order total is calculated as sum of (unit_price * quantity) for all items
- Orders have lifecycle states: CREATED -> PENDING_PAYMENT -> PAID -> SHIPPED -> DELIVERED
- Orders can be cancelled before shipping

### FR-002: Payment Processing
- Payments must use BigDecimal for all monetary calculations
- Platform fee of 2.5% is deducted from each payment
- Payment retries up to 3 times on gateway failure
- Duplicate payment detection (idempotency)
- Support multiple payment methods: credit card, debit card, bank transfer, Alipay, WeChat Pay

### FR-003: Refund Processing
- Refunds must atomically update both order status and payment record
- Batch refunds must be all-or-nothing (single transaction)
- Refund amount equals original payment amount (full refund only in MVP)
- Refund eligibility: only PAID or SHIPPED orders

### FR-004: User Management
- User registration with email validation
- Password hashing (SHA-256 in MVP, migrate to bcrypt in V2)
- Token-based authentication with 1-hour expiry
- Account suspension and reactivation

## Non-Functional Requirements

### NFR-001: Data Integrity
- All multi-table writes must use database transactions
- Proper rollback on failure
- No partial state updates

### NFR-002: Security
- No hardcoded credentials in source code
- Parameterized SQL queries (no string concatenation)
- Input validation on all endpoints
- Authentication required for all API endpoints

### NFR-003: Resource Management
- All JDBC resources must be properly closed (try-with-resources)
- Connection pool with configurable limits
- Cache with TTL to prevent memory leaks

### NFR-004: Observability
- Structured logging for all business operations
- Error logging with stack traces for unexpected failures
- Audit trail for payment and refund operations
