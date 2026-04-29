package model

import "time"

// OrderStatus represents the lifecycle state of an order.
type OrderStatus string

const (
	OrderStatusPending   OrderStatus = "pending"
	OrderStatusConfirmed OrderStatus = "confirmed"
	OrderStatusShipped   OrderStatus = "shipped"
	OrderStatusCompleted OrderStatus = "completed"
	OrderStatusCancelled OrderStatus = "cancelled"
)

// Order represents a customer order.
type Order struct {
	ID          string      `json:"id"`
	UserID      string      `json:"user_id"`
	Items       []OrderItem `json:"items"`
	TotalCents  int64       `json:"total_cents"`
	Status      OrderStatus `json:"status"`
	ShippingAddr string     `json:"shipping_address"`
	Notes       string      `json:"notes,omitempty"`
	CreatedAt   time.Time   `json:"created_at"`
	UpdatedAt   time.Time   `json:"updated_at"`
}

// OrderItem represents a single item within an order.
type OrderItem struct {
	ProductID  string `json:"product_id"`
	Name       string `json:"name"`
	Quantity   int    `json:"quantity"`
	PriceCents int64  `json:"price_cents"`
}

// CreateOrderRequest is the payload for creating a new order.
type CreateOrderRequest struct {
	UserID       string      `json:"user_id"`
	Items        []OrderItem `json:"items"`
	ShippingAddr string      `json:"shipping_address"`
	Notes        string      `json:"notes,omitempty"`
}

// OrderResponse is the public API representation of an order.
type OrderResponse struct {
	ID           string      `json:"id"`
	UserID       string      `json:"user_id"`
	Items        []OrderItem `json:"items"`
	TotalCents   int64       `json:"total_cents"`
	Status       OrderStatus `json:"status"`
	ShippingAddr string      `json:"shipping_address"`
	Notes        string      `json:"notes,omitempty"`
	CreatedAt    time.Time   `json:"created_at"`
	UpdatedAt    time.Time   `json:"updated_at"`
}

// ToResponse converts an Order to its API response form.
func (o *Order) ToResponse() OrderResponse {
	return OrderResponse{
		ID:           o.ID,
		UserID:       o.UserID,
		Items:        o.Items,
		TotalCents:   o.TotalCents,
		Status:       o.Status,
		ShippingAddr: o.ShippingAddr,
		Notes:        o.Notes,
		CreatedAt:    o.CreatedAt,
		UpdatedAt:    o.UpdatedAt,
	}
}
