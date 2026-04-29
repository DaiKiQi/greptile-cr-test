package middleware

import (
	"net/http"
	"strconv"
	"sync"
	"time"
)

const (
	// rateLimitRetryAfterSeconds is the default Retry-After header value
	// returned when a request is rate-limited.
	rateLimitRetryAfterSeconds = 1

	// rateLimitMinTokens is the minimum token count required to allow a request.
	rateLimitMinTokens = 1.0
)

// RateLimiter implements a token-bucket rate limiter.
type RateLimiter struct {
	mu         sync.Mutex
	tokens     float64
	maxTokens  float64
	refillRate float64 // tokens per second
	lastRefill time.Time
}

// NewRateLimiter creates a new token-bucket rate limiter.
// rps is the maximum requests per second; burst is the maximum burst size.
func NewRateLimiter(rps, burst int) *RateLimiter {
	return &RateLimiter{
		tokens:     float64(burst),
		maxTokens:  float64(burst),
		refillRate: float64(rps),
		lastRefill: time.Now(),
	}
}

// Allow checks whether a request is permitted under the rate limit.
func (rl *RateLimiter) Allow() bool {
	rl.mu.Lock()
	defer rl.mu.Unlock()

	rl.refillTokens()

	if rl.tokens < rateLimitMinTokens {
		return false
	}

	rl.tokens--
	return true
}

// refillTokens adds tokens based on elapsed time since last refill.
// Must be called with rl.mu held.
func (rl *RateLimiter) refillTokens() {
	now := time.Now()
	elapsed := now.Sub(rl.lastRefill).Seconds()
	rl.lastRefill = now

	rl.tokens += elapsed * rl.refillRate
	if rl.tokens > rl.maxTokens {
		rl.tokens = rl.maxTokens
	}
}

// RateLimit returns HTTP middleware that applies rate limiting using the
// provided RateLimiter.
func RateLimit(limiter *RateLimiter) func(http.Handler) http.Handler {
	return func(next http.Handler) http.Handler {
		return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			if !limiter.Allow() {
				w.Header().Set("Retry-After", strconv.Itoa(rateLimitRetryAfterSeconds))
				http.Error(w, `{"error":"rate limit exceeded"}`, http.StatusTooManyRequests)
				return
			}
			next.ServeHTTP(w, r)
		})
	}
}
