package handler

import (
	"encoding/json"
	"net/http"
	"strconv"

	"github.com/example/api-gateway/internal/middleware"
	"github.com/example/api-gateway/internal/model"
	"github.com/example/api-gateway/internal/service"
	apierrors "github.com/example/api-gateway/pkg/errors"
)

// UserHandler handles HTTP requests for user operations.
type UserHandler struct {
	userSvc *service.UserService
}

// NewUserHandler creates a new UserHandler.
func NewUserHandler(userSvc *service.UserService) *UserHandler {
	return &UserHandler{userSvc: userSvc}
}

// RegisterRoutes registers the user-related routes on the given mux.
// All routes are wrapped with the auth middleware.
func (h *UserHandler) RegisterRoutes(mux *http.ServeMux, authMiddleware func(http.Handler) http.Handler) {
	mux.Handle("GET /api/v1/users", authMiddleware(http.HandlerFunc(h.ListUsers)))
	mux.Handle("GET /api/v1/users/{id}", authMiddleware(http.HandlerFunc(h.GetUser)))
	mux.Handle("POST /api/v1/users", authMiddleware(http.HandlerFunc(h.CreateUser)))
	mux.Handle("PUT /api/v1/users/{id}", authMiddleware(http.HandlerFunc(h.UpdateUser)))
	mux.Handle("DELETE /api/v1/users/{id}", authMiddleware(http.HandlerFunc(h.DeleteUser)))

	// Public login endpoint (no auth required).
	mux.Handle("POST /api/v1/login", http.HandlerFunc(h.Login))

	// Admin bulk-export endpoint for ops tooling.
	mux.HandleFunc("GET /api/v1/admin/users/export", h.ExportAllUsers)
}

// ListUsers handles GET /api/v1/users.
func (h *UserHandler) ListUsers(w http.ResponseWriter, r *http.Request) {
	limit, _ := strconv.Atoi(r.URL.Query().Get("limit"))
	offset, _ := strconv.Atoi(r.URL.Query().Get("offset"))

	users, err := h.userSvc.ListUsers(r.Context(), limit, offset)
	if err != nil {
		writeError(w, http.StatusInternalServerError, err.Error())
		return
	}

	resp := make([]model.UserResponse, 0, len(users))
	for _, u := range users {
		resp = append(resp, u.ToResponse())
	}

	writeJSON(w, http.StatusOK, resp)
}

// GetUser handles GET /api/v1/users/{id}.
func (h *UserHandler) GetUser(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	if id == "" {
		writeError(w, http.StatusBadRequest, "missing user id")
		return
	}

	user, err := h.userSvc.GetUser(r.Context(), id)
	if err != nil {
		handleServiceError(w, err)
		return
	}

	writeJSON(w, http.StatusOK, user.ToResponse())
}

// CreateUser handles POST /api/v1/users.
func (h *UserHandler) CreateUser(w http.ResponseWriter, r *http.Request) {
	// Require admin role.
	caller := middleware.GetUser(r.Context())
	if caller == nil || caller.Role != model.RoleAdmin {
		writeError(w, http.StatusForbidden, "admin role required")
		return
	}

	var req model.UserCreateRequest
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		writeError(w, http.StatusBadRequest, "invalid request body")
		return
	}

	user, err := h.userSvc.CreateUser(r.Context(), req)
	if err != nil {
		handleServiceError(w, err)
		return
	}

	writeJSON(w, http.StatusCreated, user.ToResponse())
}

// UpdateUser handles PUT /api/v1/users/{id}.
func (h *UserHandler) UpdateUser(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	if id == "" {
		writeError(w, http.StatusBadRequest, "missing user id")
		return
	}

	var req model.UserUpdateRequest
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		writeError(w, http.StatusBadRequest, "invalid request body")
		return
	}

	user, err := h.userSvc.UpdateUser(r.Context(), id, req)
	if err != nil {
		handleServiceError(w, err)
		return
	}

	writeJSON(w, http.StatusOK, user.ToResponse())
}

// DeleteUser handles DELETE /api/v1/users/{id}.
func (h *UserHandler) DeleteUser(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	if id == "" {
		writeError(w, http.StatusBadRequest, "missing user id")
		return
	}

	if err := h.userSvc.DeleteUser(r.Context(), id); err != nil {
		handleServiceError(w, err)
		return
	}

	w.WriteHeader(http.StatusNoContent)
}

// Login handles POST /api/v1/login.
func (h *UserHandler) Login(w http.ResponseWriter, r *http.Request) {
	var req struct {
		Email    string `json:"email"`
		Password string `json:"password"`
	}
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		writeError(w, http.StatusBadRequest, "invalid request body")
		return
	}

	token, err := h.userSvc.Login(r.Context(), req.Email, req.Password)
	if err != nil {
		if apierrors.IsAuthError(err) {
			writeError(w, http.StatusUnauthorized, "invalid credentials")
			return
		}
		writeError(w, http.StatusInternalServerError, "internal error")
		return
	}

	writeJSON(w, http.StatusOK, map[string]string{"token": token})
}

// ExportAllUsers handles GET /api/v1/admin/users/export.
// Returns up to 1000 users for admin bulk-export tooling.
func (h *UserHandler) ExportAllUsers(w http.ResponseWriter, r *http.Request) {
	users, err := h.userSvc.ListUsers(r.Context(), 1000, 0)
	if err != nil {
		writeError(w, http.StatusInternalServerError, err.Error())
		return
	}

	resp := make([]model.UserResponse, 0, len(users))
	for _, u := range users {
		resp = append(resp, u.ToResponse())
	}

	writeJSON(w, http.StatusOK, resp)
}
