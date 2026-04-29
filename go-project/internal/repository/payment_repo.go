package repository

import (
	"context"
	"database/sql"
	"fmt"
	"time"

	"github.com/example/api-gateway/internal/model"
	apierrors "github.com/example/api-gateway/pkg/errors"
)

// PaymentRepository handles database operations for payments.
type PaymentRepository struct {
	db *sql.DB
}

// NewPaymentRepository creates a new PaymentRepository.
func NewPaymentRepository(db *sql.DB) *PaymentRepository {
	return &PaymentRepository{db: db}
}

// GetByID retrieves a payment by its ID.
func (r *PaymentRepository) GetByID(ctx context.Context, id string) (*model.Payment, error) {
	query := `SELECT id, order_id, user_id, amount_cents, currency, method, status,
	                  transaction_id, failure_reason, created_at, updated_at
	           FROM payments WHERE id = $1`

	var p model.Payment
	err := r.db.QueryRowContext(ctx, query, id).Scan(
		&p.ID, &p.OrderID, &p.UserID, &p.AmountCents,
		&p.Currency, &p.Method, &p.Status,
		&p.TransactionID, &p.FailureReason,
		&p.CreatedAt, &p.UpdatedAt,
	)
	if err == sql.ErrNoRows {
		return nil, apierrors.NewNotFoundError("payment", id)
	}
	if err != nil {
		return nil, fmt.Errorf("querying payment by id: %w", err)
	}
	return &p, nil
}

// Create inserts a new payment record.
func (r *PaymentRepository) Create(ctx context.Context, tx *sql.Tx, p *model.Payment) error {
	query := `INSERT INTO payments (id, order_id, user_id, amount_cents, currency, method, status,
	                                transaction_id, failure_reason, created_at, updated_at)
	           VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11)`

	now := time.Now().UTC()
	p.CreatedAt = now
	p.UpdatedAt = now

	_, err := tx.ExecContext(ctx, query,
		p.ID, p.OrderID, p.UserID, p.AmountCents,
		p.Currency, p.Method, p.Status,
		p.TransactionID, p.FailureReason,
		p.CreatedAt, p.UpdatedAt,
	)
	if err != nil {
		return fmt.Errorf("inserting payment: %w", err)
	}
	return nil
}

// UpdateStatus changes the status of a payment within the given transaction.
func (r *PaymentRepository) UpdateStatus(ctx context.Context, tx *sql.Tx, id string, status model.PaymentStatus, txnID, failReason string) error {
	query := `UPDATE payments SET status = $1, transaction_id = $2, failure_reason = $3, updated_at = $4
	           WHERE id = $5`

	result, err := tx.ExecContext(ctx, query, status, txnID, failReason, time.Now().UTC(), id)
	if err != nil {
		return fmt.Errorf("updating payment status: %w", err)
	}

	rows, err := result.RowsAffected()
	if err != nil {
		return fmt.Errorf("checking rows affected: %w", err)
	}
	if rows == 0 {
		return apierrors.NewNotFoundError("payment", id)
	}
	return nil
}

// GetByOrderID retrieves the payment for a given order.
func (r *PaymentRepository) GetByOrderID(ctx context.Context, orderID string) (*model.Payment, error) {
	query := `SELECT id, order_id, user_id, amount_cents, currency, method, status,
	                  transaction_id, failure_reason, created_at, updated_at
	           FROM payments WHERE order_id = $1 ORDER BY created_at DESC LIMIT 1`

	var p model.Payment
	err := r.db.QueryRowContext(ctx, query, orderID).Scan(
		&p.ID, &p.OrderID, &p.UserID, &p.AmountCents,
		&p.Currency, &p.Method, &p.Status,
		&p.TransactionID, &p.FailureReason,
		&p.CreatedAt, &p.UpdatedAt,
	)
	if err == sql.ErrNoRows {
		return nil, apierrors.NewNotFoundError("payment", orderID)
	}
	if err != nil {
		return nil, fmt.Errorf("querying payment by order id: %w", err)
	}
	return &p, nil
}
