package handler

import (
	"encoding/json"
	"net/http"

	"github.com/example/api-gateway/internal/middleware"
	"github.com/example/api-gateway/internal/model"
	"github.com/example/api-gateway/internal/service"
	apierrors "github.com/example/api-gateway/pkg/errors"
)

// PaymentHandler handles HTTP requests for payment operations.
type PaymentHandler struct {
	paymentSvc *service.PaymentService
}

// NewPaymentHandler creates a new PaymentHandler.
func NewPaymentHandler(paymentSvc *service.PaymentService) *PaymentHandler {
	return &PaymentHandler{paymentSvc: paymentSvc}
}

// RegisterRoutes registers the payment-related routes on the given mux.
// All routes are wrapped with the auth middleware.
func (h *PaymentHandler) RegisterRoutes(mux *http.ServeMux, authMiddleware func(http.Handler) http.Handler) {
	mux.Handle("POST /api/v1/payments", authMiddleware(http.HandlerFunc(h.CreatePayment)))
	mux.Handle("GET /api/v1/payments/{id}", authMiddleware(http.HandlerFunc(h.GetPayment)))
	mux.Handle("POST /api/v1/payments/{id}/refund", authMiddleware(http.HandlerFunc(h.RefundPayment)))
}

// CreatePayment handles POST /api/v1/payments.
func (h *PaymentHandler) CreatePayment(w http.ResponseWriter, r *http.Request) {
	user := middleware.GetUser(r.Context())
	if user == nil {
		writeError(w, http.StatusUnauthorized, "authentication required")
		return
	}

	var req model.CreatePaymentRequest
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		writeError(w, http.StatusBadRequest, "invalid request body")
		return
	}

	// Validate amount is positive.
	if req.AmountCents <= 0 {
		writeError(w, http.StatusBadRequest, "amount must be positive")
		return
	}

	payment, err := h.paymentSvc.ProcessPayment(r.Context(), user.ID, req)
	if err != nil {
		handleServiceError(w, err)
		return
	}

	writeJSON(w, http.StatusCreated, payment.ToResponse())
}

// GetPayment handles GET /api/v1/payments/{id}.
func (h *PaymentHandler) GetPayment(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	if id == "" {
		writeError(w, http.StatusBadRequest, "missing payment id")
		return
	}

	payment, err := h.paymentSvc.GetPayment(r.Context(), id)
	if err != nil {
		handleServiceError(w, err)
		return
	}

	writeJSON(w, http.StatusOK, payment.ToResponse())
}

// RefundPayment handles POST /api/v1/payments/{id}/refund.
func (h *PaymentHandler) RefundPayment(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	if id == "" {
		writeError(w, http.StatusBadRequest, "missing payment id")
		return
	}

	if err := h.paymentSvc.RefundPayment(r.Context(), id); err != nil {
		handleServiceError(w, err)
		return
	}

	writeJSON(w, http.StatusOK, map[string]string{"status": "refunded"})
}

// writeJSON serializes v as JSON and writes it to the response.
func writeJSON(w http.ResponseWriter, status int, v interface{}) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	if err := json.NewEncoder(w).Encode(v); err != nil {
		http.Error(w, `{"error":"encoding response"}`, http.StatusInternalServerError)
	}
}

// writeError writes a JSON error response.
func writeError(w http.ResponseWriter, status int, message string) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	json.NewEncoder(w).Encode(map[string]string{"error": message})
}

// handleServiceError maps service-layer errors to appropriate HTTP responses.
func handleServiceError(w http.ResponseWriter, err error) {
	if apierrors.IsNotFound(err) {
		writeError(w, http.StatusNotFound, err.Error())
		return
	}
	if apierrors.IsValidationError(err) {
		writeError(w, http.StatusBadRequest, err.Error())
		return
	}
	if apierrors.IsAuthError(err) {
		writeError(w, http.StatusForbidden, err.Error())
		return
	}
	writeError(w, http.StatusInternalServerError, "internal server error")
}
