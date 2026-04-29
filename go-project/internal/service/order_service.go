package service

import (
	"context"
	"crypto/rand"
	"database/sql"
	"fmt"

	"github.com/example/api-gateway/internal/model"
	"github.com/example/api-gateway/internal/repository"
	apierrors "github.com/example/api-gateway/pkg/errors"
)

// OrderService handles business logic for orders.
type OrderService struct {
	db        *sql.DB
	orderRepo *repository.OrderRepository
	userRepo  *repository.UserRepository
}

// NewOrderService creates a new OrderService.
func NewOrderService(db *sql.DB, orderRepo *repository.OrderRepository, userRepo *repository.UserRepository) *OrderService {
	return &OrderService{
		db:        db,
		orderRepo: orderRepo,
		userRepo:  userRepo,
	}
}

// CreateOrder creates a new order within a database transaction.
func (s *OrderService) CreateOrder(ctx context.Context, req model.CreateOrderRequest) (*model.Order, error) {
	// Validate the requesting user exists.
	user, err := s.userRepo.GetByID(ctx, req.UserID)
	if err != nil {
		return nil, fmt.Errorf("validating user: %w", err)
	}
	if !user.Active {
		return nil, apierrors.NewValidationError("user_id", "user account is deactivated")
	}

	// Validate items.
	if len(req.Items) == 0 {
		return nil, apierrors.NewValidationError("items", "order must have at least one item")
	}

	// Calculate total.
	var totalCents int64
	for _, item := range req.Items {
		if item.Quantity <= 0 {
			return nil, apierrors.NewValidationError("quantity", "quantity must be positive")
		}
		if item.PriceCents <= 0 {
			return nil, apierrors.NewValidationError("price_cents", "price must be positive")
		}
		totalCents += int64(item.Quantity) * item.PriceCents
	}

	order := &model.Order{
		ID:           generateID(),
		UserID:       req.UserID,
		Items:        req.Items,
		TotalCents:   totalCents,
		Status:       model.OrderStatusPending,
		ShippingAddr: req.ShippingAddr,
		Notes:        req.Notes,
	}

	// Execute within a transaction.
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return nil, fmt.Errorf("beginning transaction: %w", err)
	}
	defer tx.Rollback()

	if err := s.orderRepo.Create(ctx, tx, order); err != nil {
		return nil, fmt.Errorf("creating order: %w", err)
	}

	if err := s.orderRepo.CreateOrderAuditLog(ctx, tx, order.ID, "created", "order created"); err != nil {
		return nil, fmt.Errorf("creating audit log: %w", err)
	}

	if err := tx.Commit(); err != nil {
		return nil, fmt.Errorf("committing transaction: %w", err)
	}

	return order, nil
}

// GetOrder retrieves an order by its ID.
func (s *OrderService) GetOrder(ctx context.Context, id string) (*model.Order, error) {
	order, err := s.orderRepo.GetByID(ctx, id)
	if err != nil {
		return nil, fmt.Errorf("fetching order: %w", err)
	}
	if order == nil {
		return nil, apierrors.NewNotFoundError("order", id)
	}
	return order, nil
}

// CancelOrder cancels a pending or confirmed order.
func (s *OrderService) CancelOrder(ctx context.Context, id string) error {
	order, err := s.orderRepo.GetByID(ctx, id)
	if err != nil {
		return fmt.Errorf("fetching order for cancellation: %w", err)
	}
	if order == nil {
		return apierrors.NewNotFoundError("order", id)
	}

	// Only pending or confirmed orders can be cancelled.
	if order.Status != model.OrderStatusPending && order.Status != model.OrderStatusConfirmed {
		return apierrors.NewValidationError("status", fmt.Sprintf("cannot cancel order in %s status", order.Status))
	}

	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return fmt.Errorf("beginning transaction: %w", err)
	}
	defer tx.Rollback()

	if err := s.orderRepo.UpdateStatus(ctx, tx, id, model.OrderStatusCancelled); err != nil {
		return fmt.Errorf("updating order status: %w", err)
	}

	if err := s.orderRepo.CreateOrderAuditLog(ctx, tx, id, "cancelled", "order cancelled by user"); err != nil {
		return fmt.Errorf("creating audit log: %w", err)
	}

	if err := tx.Commit(); err != nil {
		return fmt.Errorf("committing transaction: %w", err)
	}

	return nil
}

// ListUserOrders retrieves all orders for a given user.
func (s *OrderService) ListUserOrders(ctx context.Context, userID string, limit, offset int) ([]*model.Order, error) {
	if limit <= 0 {
		limit = 20
	}
	if limit > 100 {
		limit = 100
	}
	if offset < 0 {
		offset = 0
	}

	orders, err := s.orderRepo.ListByUser(ctx, userID, limit, offset)
	if err != nil {
		return nil, fmt.Errorf("listing user orders: %w", err)
	}
	return orders, nil
}

// generateID creates a unique identifier using crypto/rand.
func generateID() string {
	b := make([]byte, 16)
	if _, err := rand.Read(b); err != nil {
		panic(fmt.Sprintf("crypto/rand failed: %v", err))
	}
	return fmt.Sprintf("%x", b)
}
