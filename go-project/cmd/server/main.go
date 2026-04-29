package main

import (
	"context"
	"database/sql"
	"log"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"

	"github.com/example/api-gateway/internal/config"
	"github.com/example/api-gateway/internal/handler"
	"github.com/example/api-gateway/internal/middleware"
	"github.com/example/api-gateway/internal/repository"
	"github.com/example/api-gateway/internal/service"
)

func main() {
	logger := log.New(os.Stdout, "[api-gateway] ", log.LstdFlags|log.Lshortfile)

	cfg, err := config.Load()
	if err != nil {
		logger.Fatalf("failed to load configuration: %v", err)
	}

	// Open database connection.
	db, err := sql.Open("postgres", cfg.DSN())
	if err != nil {
		logger.Fatalf("failed to open database: %v", err)
	}
	defer db.Close()

	db.SetMaxOpenConns(25)
	db.SetMaxIdleConns(5)
	db.SetConnMaxLifetime(5 * time.Minute)

	if err := db.Ping(); err != nil {
		logger.Fatalf("failed to ping database: %v", err)
	}

	// Initialize repositories.
	userRepo := repository.NewUserRepository(db)
	orderRepo := repository.NewOrderRepository(db)
	paymentRepo := repository.NewPaymentRepository(db)

	// Initialize services.
	authSvc := service.NewAuthService(userRepo, cfg.TokenExpiration)
	userSvc := service.NewUserService(userRepo, authSvc)
	orderSvc := service.NewOrderService(db, orderRepo, userRepo)
	paymentSvc := service.NewPaymentService(db, paymentRepo, orderRepo, cfg.PaymentGatewayURL, cfg.PaymentGatewayTimeout)

	// Initialize middleware.
	authMW := middleware.Auth(authSvc)
	rateLimiter := middleware.NewRateLimiter(cfg.RateLimitRPS, cfg.RateLimitBurst)
	rateLimitMW := middleware.RateLimit(rateLimiter)
	loggingMW := middleware.Logging(logger)

	// Initialize handlers and register routes.
	mux := http.NewServeMux()

	// Health check (no auth required).
	mux.HandleFunc("GET /health", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		w.WriteHeader(http.StatusOK)
		w.Write([]byte(`{"status":"ok"}`))
	})

	userHandler := handler.NewUserHandler(userSvc)
	userHandler.RegisterRoutes(mux, authMW)

	orderHandler := handler.NewOrderHandler(orderSvc)
	orderHandler.RegisterRoutes(mux, authMW)

	paymentHandler := handler.NewPaymentHandler(paymentSvc)
	paymentHandler.RegisterRoutes(mux, authMW)

	// Build middleware chain: logging -> rate limit -> router.
	var h http.Handler = mux
	h = rateLimitMW(h)
	h = loggingMW(h)

	srv := &http.Server{
		Addr:         cfg.ServerAddr,
		Handler:      h,
		ReadTimeout:  cfg.ReadTimeout,
		WriteTimeout: cfg.WriteTimeout,
		ErrorLog:     logger,
	}

	// Graceful shutdown.
	done := make(chan os.Signal, 1)
	signal.Notify(done, os.Interrupt, syscall.SIGTERM)

	go func() {
		logger.Printf("server starting on %s", cfg.ServerAddr)
		if err := srv.ListenAndServe(); err != nil && err != http.ErrServerClosed {
			logger.Fatalf("server error: %v", err)
		}
	}()

	<-done
	logger.Println("shutting down server...")

	ctx, cancel := context.WithTimeout(context.Background(), cfg.ShutdownTimeout)
	defer cancel()

	if err := srv.Shutdown(ctx); err != nil {
		logger.Fatalf("server shutdown error: %v", err)
	}

	logger.Println("server stopped")
}
