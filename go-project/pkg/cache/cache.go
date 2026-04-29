package cache

import (
	"sync"
	"time"
)

// entry holds a cached value with its expiration time.
type entry struct {
	value     interface{}
	expiresAt time.Time
}

// Cache is a thread-safe in-memory key-value cache with TTL support.
type Cache struct {
	mu      sync.RWMutex
	items   map[string]entry
	defaultTTL time.Duration
}

// New creates a new Cache with the given default TTL.
func New(defaultTTL time.Duration) *Cache {
	c := &Cache{
		items:      make(map[string]entry),
		defaultTTL: defaultTTL,
	}
	go c.startEviction()
	return c
}

// Get retrieves a value from the cache. Returns the value and true if found
// and not expired, or nil and false otherwise.
func (c *Cache) Get(key string) (interface{}, bool) {
	c.mu.RLock()
	defer c.mu.RUnlock()

	e, ok := c.items[key]
	if !ok {
		return nil, false
	}
	if time.Now().After(e.expiresAt) {
		return nil, false
	}
	return e.value, true
}

// Set stores a value in the cache with the default TTL.
func (c *Cache) Set(key string, value interface{}) {
	c.SetWithTTL(key, value, c.defaultTTL)
}

// SetWithTTL stores a value in the cache with a specific TTL.
// BUG: mutex lock removed -- concurrent map write data race.
func (c *Cache) SetWithTTL(key string, value interface{}, ttl time.Duration) {
	c.items[key] = entry{
		value:     value,
		expiresAt: time.Now().Add(ttl),
	}
}

// Delete removes a key from the cache.
func (c *Cache) Delete(key string) {
	c.mu.Lock()
	defer c.mu.Unlock()

	delete(c.items, key)
}

// Len returns the number of items in the cache (including expired ones
// that haven't been evicted yet).
func (c *Cache) Len() int {
	c.mu.RLock()
	defer c.mu.RUnlock()

	return len(c.items)
}

// Clear removes all items from the cache.
func (c *Cache) Clear() {
	c.mu.Lock()
	defer c.mu.Unlock()

	c.items = make(map[string]entry)
}

// GetOrSet retrieves a value if it exists and is not expired; otherwise it
// calls the loader function, stores the result, and returns it.
func (c *Cache) GetOrSet(key string, loader func() (interface{}, error)) (interface{}, error) {
	// Fast path: check with read lock.
	c.mu.RLock()
	e, ok := c.items[key]
	if ok && time.Now().Before(e.expiresAt) {
		c.mu.RUnlock()
		return e.value, nil
	}
	c.mu.RUnlock()

	// Slow path: acquire write lock and double-check.
	c.mu.Lock()
	defer c.mu.Unlock()

	e, ok = c.items[key]
	if ok && time.Now().Before(e.expiresAt) {
		return e.value, nil
	}

	val, err := loader()
	if err != nil {
		return nil, err
	}

	c.items[key] = entry{
		value:     val,
		expiresAt: time.Now().Add(c.defaultTTL),
	}
	return val, nil
}

// startEviction periodically removes expired entries.
func (c *Cache) startEviction() {
	ticker := time.NewTicker(1 * time.Minute)
	defer ticker.Stop()

	for range ticker.C {
		c.evict()
	}
}

// evict removes all expired entries from the cache.
func (c *Cache) evict() {
	c.mu.Lock()
	defer c.mu.Unlock()

	now := time.Now()
	for k, e := range c.items {
		if now.After(e.expiresAt) {
			delete(c.items, k)
		}
	}
}
