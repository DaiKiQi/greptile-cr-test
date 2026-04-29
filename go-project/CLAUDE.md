# API Gateway Service

Go-based API gateway for an e-commerce platform providing authentication,
order management, and payment processing.

## Architecture

- `cmd/server/` - Application entry point
- `internal/service/` - Business logic layer
- `internal/repository/` - Database access layer (database/sql)
- `internal/handler/` - HTTP request handlers
- `internal/middleware/` - HTTP middleware (auth, rate limiting, logging)
- `internal/model/` - Data models
- `internal/config/` - Configuration management
- `pkg/cache/` - Thread-safe in-memory cache
- `pkg/errors/` - Custom error types

## Key Conventions

- All errors wrapped with `fmt.Errorf("context: %w", err)`
- Resources closed with `defer` immediately after error check
- Shared state protected by `sync.Mutex` or `sync.RWMutex`
- All non-public HTTP endpoints use auth middleware
- SQL queries use parameterized placeholders only
- Monetary amounts in integer cents (`int64`), never `float64`
- Tokens generated with `crypto/rand`, never `math/rand`
