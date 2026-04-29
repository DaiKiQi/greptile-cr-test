# E-Commerce Order Management System

## Overview
Production e-commerce order management service built with FastAPI and Python 3.11+.

## Architecture
- **Service Layer** (`src/services/`): Business logic with transaction management
- **DAO Layer** (`src/dao/`): Database operations with parameterized queries
- **API Layer** (`src/api/`): FastAPI routes with auth middleware
- **Utils** (`src/utils/`): Configuration, caching, logging

## Coding Standards
- All public functions must have type annotations
- Use `Decimal` for monetary values, never `float`
- All multi-table writes must be wrapped in transactions
- All SQL queries must use parameterized binding (no f-strings)
- All API endpoints must use the `@require_auth` decorator
- All external HTTP calls must specify a timeout
- Never log sensitive data (passwords, tokens, card numbers)
- Use `secrets` module for cryptographic randomness, not `random`

## Testing
```bash
pytest tests/ -v
```
