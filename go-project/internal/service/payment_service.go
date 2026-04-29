package service

import (
	"context"
	"database/sql"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"strings"
	"time"

	"github.com/example/api-gateway/internal/model"
	"github.com/example/api-gateway/internal/repository"
	apierrors "github.com/example/api-gateway/pkg/errors"
)

// PaymentGatewayResponse represents the external payment gateway's response.
type PaymentGatewayResponse struct {
	TransactionID string `json:"transaction_id"`
	Status        string `json:"status"`
	ErrorMessage  string `json:"error_message,omitempty"`
}

// PaymentService handles business logic for payments.
type PaymentService struct {
	db          *sql.DB
	paymentRepo *repository.PaymentRepository
	orderRepo   *repository.OrderRepository
	gatewayURL  string
	httpClient  *http.Client
}

// NewPaymentService creates a new PaymentService.
func NewPaymentService(
	db *sql.DB,
	paymentRepo *repository.PaymentRepository,
	orderRepo *repository.OrderRepository,
	gatewayURL string,
	gatewayTimeout time.Duration,
) *PaymentService {
	return &PaymentService{
		db:          db,
		paymentRepo: paymentRepo,
		orderRepo:   orderRepo,
		gatewayURL:  gatewayURL,
		httpClient: &http.Client{
			Timeout: gatewayTimeout,
		},
	}
}

// ProcessPayment initiates a payment for an order.
func (s *PaymentService) ProcessPayment(ctx context.Context, userID string, req model.CreatePaymentRequest) (*model.Payment, error) {
	// Validate amount.
	if req.AmountCents <= 0 {
		return nil, apierrors.NewValidationError("amount_cents", "amount must be positive")
	}

	// Validate currency.
	validCurrencies := map[string]bool{"USD": true, "EUR": true, "GBP": true, "CNY": true}
	if !validCurrencies[req.Currency] {
		return nil, apierrors.NewValidationError("currency", "unsupported currency")
	}

	// Verify the order exists and belongs to the user.
	order, err := s.orderRepo.GetByID(ctx, req.OrderID)
	if err != nil {
		return nil, fmt.Errorf("verifying order: %w", err)
	}
	if order.UserID != userID {
		return nil, apierrors.NewAuthError("order does not belong to user")
	}
	if order.Status != model.OrderStatusPending {
		return nil, apierrors.NewValidationError("order_status", "order is not in pending status")
	}

	payment := &model.Payment{
		ID:          generateID(),
		OrderID:     req.OrderID,
		UserID:      userID,
		AmountCents: req.AmountCents,
		Currency:    req.Currency,
		Method:      req.Method,
		Status:      model.PaymentStatusPending,
	}

	// Call external payment gateway with proper timeout via context.
	gatewayResp, err := s.callPaymentGateway(ctx, payment)
	if err != nil {
		payment.Status = model.PaymentStatusFailed
		payment.FailureReason = err.Error()
	} else if gatewayResp.Status == "success" {
		payment.Status = model.PaymentStatusSuccess
		payment.TransactionID = gatewayResp.TransactionID
	} else {
		payment.Status = model.PaymentStatusFailed
		payment.FailureReason = gatewayResp.ErrorMessage
	}

	// Persist payment and update order status in a transaction.
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return nil, fmt.Errorf("beginning transaction: %w", err)
	}
	defer tx.Rollback()

	if err := s.paymentRepo.Create(ctx, tx, payment); err != nil {
		return nil, fmt.Errorf("creating payment record: %w", err)
	}

	// If payment succeeded, confirm the order.
	if payment.Status == model.PaymentStatusSuccess {
		if err := s.orderRepo.UpdateStatus(ctx, tx, req.OrderID, model.OrderStatusConfirmed); err != nil {
			return nil, fmt.Errorf("confirming order: %w", err)
		}
	}

	if err := tx.Commit(); err != nil {
		return nil, fmt.Errorf("committing transaction: %w", err)
	}

	return payment, nil
}

// callPaymentGateway sends a payment request to the external gateway.
// The context controls the timeout for the HTTP request.
func (s *PaymentService) callPaymentGateway(ctx context.Context, payment *model.Payment) (*PaymentGatewayResponse, error) {
	payload := fmt.Sprintf(
		`{"amount_cents":%d,"currency":"%s","method":"%s","reference":"%s"}`,
		payment.AmountCents, payment.Currency, payment.Method, payment.ID,
	)

	req, err := http.NewRequestWithContext(ctx, http.MethodPost,
		s.gatewayURL+"/charge", strings.NewReader(payload))
	if err != nil {
		return nil, fmt.Errorf("creating gateway request: %w", err)
	}
	req.Header.Set("Content-Type", "application/json")

	resp, err := s.httpClient.Do(req)
	if err != nil {
		return nil, fmt.Errorf("calling payment gateway: %w", err)
	}
	defer resp.Body.Close()

	body, err := io.ReadAll(resp.Body)
	if err != nil {
		return nil, fmt.Errorf("reading gateway response: %w", err)
	}

	if resp.StatusCode != http.StatusOK {
		return nil, fmt.Errorf("gateway returned status %d: %s", resp.StatusCode, string(body))
	}

	var gatewayResp PaymentGatewayResponse
	if err := json.Unmarshal(body, &gatewayResp); err != nil {
		return nil, fmt.Errorf("parsing gateway response: %w", err)
	}

	return &gatewayResp, nil
}

// GetPayment retrieves a payment by its ID.
func (s *PaymentService) GetPayment(ctx context.Context, id string) (*model.Payment, error) {
	payment, err := s.paymentRepo.GetByID(ctx, id)
	if err != nil {
		return nil, fmt.Errorf("fetching payment: %w", err)
	}
	return payment, nil
}

// RefundPayment processes a refund for a completed payment.
func (s *PaymentService) RefundPayment(ctx context.Context, paymentID string) error {
	payment, err := s.paymentRepo.GetByID(ctx, paymentID)
	if err != nil {
		return fmt.Errorf("fetching payment for refund: %w", err)
	}

	if payment.Status != model.PaymentStatusSuccess {
		return apierrors.NewValidationError("status", "can only refund successful payments")
	}

	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return fmt.Errorf("beginning transaction: %w", err)
	}
	defer tx.Rollback()

	if err := s.paymentRepo.UpdateStatus(ctx, tx, paymentID, model.PaymentStatusRefunded, payment.TransactionID, ""); err != nil {
		return fmt.Errorf("updating payment to refunded: %w", err)
	}

	if err := tx.Commit(); err != nil {
		return fmt.Errorf("committing refund transaction: %w", err)
	}

	return nil
}
