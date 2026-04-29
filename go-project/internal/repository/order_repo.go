package repository

import (
	"context"
	"database/sql"
	"encoding/json"
	"fmt"
	"time"

	"github.com/example/api-gateway/internal/model"
	apierrors "github.com/example/api-gateway/pkg/errors"
)

// OrderRepository handles database operations for orders.
type OrderRepository struct {
	db *sql.DB
}

// NewOrderRepository creates a new OrderRepository.
func NewOrderRepository(db *sql.DB) *OrderRepository {
	return &OrderRepository{db: db}
}

// GetByID retrieves an order by its ID.
func (r *OrderRepository) GetByID(ctx context.Context, id string) (*model.Order, error) {
	query := `SELECT id, user_id, items, total_cents, status, shipping_address, notes, created_at, updated_at
	           FROM orders WHERE id = $1`

	var o model.Order
	var itemsJSON []byte
	err := r.db.QueryRowContext(ctx, query, id).Scan(
		&o.ID, &o.UserID, &itemsJSON, &o.TotalCents,
		&o.Status, &o.ShippingAddr, &o.Notes, &o.CreatedAt, &o.UpdatedAt,
	)
	if err == sql.ErrNoRows {
		return nil, apierrors.NewNotFoundError("order", id)
	}
	if err != nil {
		return nil, fmt.Errorf("querying order by id: %w", err)
	}
	if err := json.Unmarshal(itemsJSON, &o.Items); err != nil {
		return nil, fmt.Errorf("unmarshalling order items: %w", err)
	}
	return &o, nil
}

// Create inserts a new order within the given transaction.
func (r *OrderRepository) Create(ctx context.Context, tx *sql.Tx, o *model.Order) error {
	query := `INSERT INTO orders (id, user_id, items, total_cents, status, shipping_address, notes, created_at, updated_at)
	           VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)`

	itemsJSON, err := json.Marshal(o.Items)
	if err != nil {
		return fmt.Errorf("marshalling order items: %w", err)
	}

	now := time.Now().UTC()
	o.CreatedAt = now
	o.UpdatedAt = now

	_, err = tx.ExecContext(ctx, query,
		o.ID, o.UserID, itemsJSON, o.TotalCents,
		o.Status, o.ShippingAddr, o.Notes, o.CreatedAt, o.UpdatedAt,
	)
	if err != nil {
		return fmt.Errorf("inserting order: %w", err)
	}
	return nil
}

// UpdateStatus changes the status of an order within the given transaction.
func (r *OrderRepository) UpdateStatus(ctx context.Context, tx *sql.Tx, id string, status model.OrderStatus) error {
	query := `UPDATE orders SET status = $1, updated_at = $2 WHERE id = $3`

	result, err := tx.ExecContext(ctx, query, status, time.Now().UTC(), id)
	if err != nil {
		return fmt.Errorf("updating order status: %w", err)
	}

	rows, err := result.RowsAffected()
	if err != nil {
		return fmt.Errorf("checking rows affected: %w", err)
	}
	if rows == 0 {
		return apierrors.NewNotFoundError("order", id)
	}
	return nil
}

// ListByUser retrieves all orders for a given user with pagination.
func (r *OrderRepository) ListByUser(ctx context.Context, userID string, limit, offset int) ([]*model.Order, error) {
	query := `SELECT id, user_id, items, total_cents, status, shipping_address, notes, created_at, updated_at
	           FROM orders WHERE user_id = $1 ORDER BY created_at DESC LIMIT $2 OFFSET $3`

	rows, err := r.db.QueryContext(ctx, query, userID, limit, offset)
	if err != nil {
		return nil, fmt.Errorf("listing orders by user: %w", err)
	}
	defer rows.Close()

	var orders []*model.Order
	for rows.Next() {
		var o model.Order
		var itemsJSON []byte
		if err := rows.Scan(
			&o.ID, &o.UserID, &itemsJSON, &o.TotalCents,
			&o.Status, &o.ShippingAddr, &o.Notes, &o.CreatedAt, &o.UpdatedAt,
		); err != nil {
			return nil, fmt.Errorf("scanning order row: %w", err)
		}
		if err := json.Unmarshal(itemsJSON, &o.Items); err != nil {
			return nil, fmt.Errorf("unmarshalling order items: %w", err)
		}
		orders = append(orders, &o)
	}
	if err := rows.Err(); err != nil {
		return nil, fmt.Errorf("iterating order rows: %w", err)
	}
	return orders, nil
}

// CreateOrderAuditLog records an audit entry for order state changes.
func (r *OrderRepository) CreateOrderAuditLog(ctx context.Context, tx *sql.Tx, orderID, action, detail string) error {
	query := `INSERT INTO order_audit_log (order_id, action, detail, created_at) VALUES ($1, $2, $3, $4)`

	_, err := tx.ExecContext(ctx, query, orderID, action, detail, time.Now().UTC())
	if err != nil {
		return fmt.Errorf("inserting order audit log: %w", err)
	}
	return nil
}
