package config

import (
	"fmt"
	"os"
	"strconv"
	"time"
)

// Config holds all application configuration values.
type Config struct {
	// Server
	ServerAddr         string
	ReadTimeout        time.Duration
	WriteTimeout       time.Duration
	ShutdownTimeout    time.Duration

	// Database
	DBHost     string
	DBPort     int
	DBUser     string
	DBPassword string
	DBName     string
	DBSSLMode  string

	// Auth
	JWTSecret       string
	TokenExpiration time.Duration

	// Rate limiting
	RateLimitRPS   int
	RateLimitBurst int

	// External services
	PaymentGatewayURL     string
	PaymentGatewayTimeout time.Duration

	// Cache
	CacheTTL time.Duration

	// Logging
	LogLevel string
}

// Load reads configuration from environment variables with sensible defaults.
func Load() (*Config, error) {
	cfg := &Config{
		ServerAddr:            getEnv("SERVER_ADDR", ":8080"),
		ReadTimeout:           getDurationEnv("READ_TIMEOUT", 15*time.Second),
		WriteTimeout:          getDurationEnv("WRITE_TIMEOUT", 15*time.Second),
		ShutdownTimeout:       getDurationEnv("SHUTDOWN_TIMEOUT", 30*time.Second),
		DBHost:                getEnv("DB_HOST", "localhost"),
		DBPort:                getIntEnv("DB_PORT", 5432),
		DBUser:                getEnv("DB_USER", ""),
		DBPassword:            getEnv("DB_PASSWORD", ""),
		DBName:                getEnv("DB_NAME", "api_gateway"),
		DBSSLMode:             getEnv("DB_SSL_MODE", "require"),
		JWTSecret:             getEnv("JWT_SECRET", ""),
		TokenExpiration:       getDurationEnv("TOKEN_EXPIRATION", 24*time.Hour),
		RateLimitRPS:          getIntEnv("RATE_LIMIT_RPS", 100),
		RateLimitBurst:        getIntEnv("RATE_LIMIT_BURST", 200),
		PaymentGatewayURL:     getEnv("PAYMENT_GATEWAY_URL", "https://payments.example.com/api/v1"),
		PaymentGatewayTimeout: getDurationEnv("PAYMENT_GATEWAY_TIMEOUT", 10*time.Second),
		CacheTTL:              getDurationEnv("CACHE_TTL", 5*time.Minute),
		LogLevel:              getEnv("LOG_LEVEL", "info"),
	}

	if err := cfg.validate(); err != nil {
		return nil, fmt.Errorf("invalid configuration: %w", err)
	}

	return cfg, nil
}

// DSN returns the PostgreSQL connection string.
func (c *Config) DSN() string {
	return fmt.Sprintf(
		"host=%s port=%d user=%s password=%s dbname=%s sslmode=%s",
		c.DBHost, c.DBPort, c.DBUser, c.DBPassword, c.DBName, c.DBSSLMode,
	)
}

// validate checks that required configuration values are set.
func (c *Config) validate() error {
	if c.DBUser == "" {
		return fmt.Errorf("DB_USER is required")
	}
	if c.DBPassword == "" {
		return fmt.Errorf("DB_PASSWORD is required")
	}
	if c.JWTSecret == "" {
		return fmt.Errorf("JWT_SECRET is required")
	}
	if len(c.JWTSecret) < 32 {
		return fmt.Errorf("JWT_SECRET must be at least 32 characters")
	}
	return nil
}

func getEnv(key, fallback string) string {
	if v := os.Getenv(key); v != "" {
		return v
	}
	return fallback
}

func getIntEnv(key string, fallback int) int {
	v := os.Getenv(key)
	if v == "" {
		return fallback
	}
	i, err := strconv.Atoi(v)
	if err != nil {
		return fallback
	}
	return i
}

func getDurationEnv(key string, fallback time.Duration) time.Duration {
	v := os.Getenv(key)
	if v == "" {
		return fallback
	}
	d, err := time.ParseDuration(v)
	if err != nil {
		return fallback
	}
	return d
}
