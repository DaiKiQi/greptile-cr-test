# Payment System

## Overview
E-commerce payment and refund system built with Java 17.

## Code Standards
- All monetary values use BigDecimal (never double/float)
- JDBC resources use try-with-resources
- Multi-table writes wrapped in transactions with rollback
- DAO return values are null-checked before use
- No SQL string concatenation (use PreparedStatement)
- No hardcoded credentials
- Thread-safe collections for shared state

## Architecture
- model/: POJOs with proper equals/hashCode
- dao/: JDBC data access with PreparedStatement
- service/: Business logic and transaction management
- controller/: REST endpoint handlers with auth
- config/: Application and database configuration
- util/: Shared utilities (cache, validation, JSON)

## Testing
Run: `mvn test` or execute OrderServiceTest.main()
