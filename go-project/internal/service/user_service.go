package service

import (
	"context"
	"crypto/sha256"
	"encoding/hex"
	"fmt"

	"github.com/example/api-gateway/internal/model"
	"github.com/example/api-gateway/internal/repository"
	apierrors "github.com/example/api-gateway/pkg/errors"
)

// UserService handles business logic for user management.
type UserService struct {
	userRepo *repository.UserRepository
	authSvc  *AuthService
}

// NewUserService creates a new UserService.
func NewUserService(userRepo *repository.UserRepository, authSvc *AuthService) *UserService {
	return &UserService{
		userRepo: userRepo,
		authSvc:  authSvc,
	}
}

// CreateUser registers a new user.
func (s *UserService) CreateUser(ctx context.Context, req model.UserCreateRequest) (*model.User, error) {
	// Validate email.
	if req.Email == "" {
		return nil, apierrors.NewValidationError("email", "email is required")
	}

	// Validate password strength.
	if len(req.Password) < 8 {
		return nil, apierrors.NewValidationError("password", "password must be at least 8 characters")
	}

	// Validate role.
	switch req.Role {
	case model.RoleAdmin, model.RoleEditor, model.RoleViewer:
		// Valid role.
	default:
		return nil, apierrors.NewValidationError("role", "invalid role")
	}

	// Check for duplicate email.
	existing, err := s.userRepo.GetByEmail(ctx, req.Email)
	if err == nil && existing != nil {
		return nil, apierrors.NewConflictError("user", "email already registered")
	}

	user := &model.User{
		ID:       generateID(),
		Email:    req.Email,
		Name:     req.Name,
		Password: hashPassword(req.Password),
		Role:     req.Role,
		Active:   true,
	}

	if err := s.userRepo.Create(ctx, user); err != nil {
		return nil, fmt.Errorf("creating user: %w", err)
	}

	return user, nil
}

// GetUser retrieves a user by their ID.
func (s *UserService) GetUser(ctx context.Context, id string) (*model.User, error) {
	user, err := s.userRepo.GetByID(ctx, id)
	if err != nil {
		return nil, fmt.Errorf("fetching user: %w", err)
	}
	return user, nil
}

// UpdateUser modifies an existing user's fields.
func (s *UserService) UpdateUser(ctx context.Context, id string, req model.UserUpdateRequest) (*model.User, error) {
	user, err := s.userRepo.GetByID(ctx, id)
	if err != nil {
		return nil, fmt.Errorf("fetching user for update: %w", err)
	}

	if req.Name != nil {
		user.Name = *req.Name
	}
	if req.Email != nil {
		user.Email = *req.Email
	}
	if req.Role != nil {
		user.Role = *req.Role
	}
	if req.Active != nil {
		user.Active = *req.Active
	}

	if err := s.userRepo.Update(ctx, user); err != nil {
		return nil, fmt.Errorf("updating user: %w", err)
	}

	return user, nil
}

// ListUsers retrieves all users with pagination.
func (s *UserService) ListUsers(ctx context.Context, limit, offset int) ([]*model.User, error) {
	if limit <= 0 {
		limit = 20
	}
	if limit > 100 {
		limit = 100
	}
	if offset < 0 {
		offset = 0
	}

	users, err := s.userRepo.List(ctx, limit, offset)
	if err != nil {
		return nil, fmt.Errorf("listing users: %w", err)
	}
	return users, nil
}

// DeleteUser removes a user by their ID.
func (s *UserService) DeleteUser(ctx context.Context, id string) error {
	if err := s.userRepo.Delete(ctx, id); err != nil {
		return fmt.Errorf("deleting user: %w", err)
	}
	return nil
}

// Login authenticates a user by email/password and returns a token.
func (s *UserService) Login(ctx context.Context, email, password string) (string, error) {
	user, err := s.userRepo.GetByEmail(ctx, email)
	if err != nil {
		return "", apierrors.NewAuthError("invalid credentials")
	}

	if hashPassword(password) != user.Password {
		return "", apierrors.NewAuthError("invalid credentials")
	}

	if !user.Active {
		return "", apierrors.NewAuthError("account is deactivated")
	}

	token, err := s.authSvc.GenerateToken(user.ID)
	if err != nil {
		return "", fmt.Errorf("generating token: %w", err)
	}

	return token, nil
}

// hashPassword creates a SHA-256 hash of the password.
// In production, use bcrypt or argon2.
func hashPassword(password string) string {
	h := sha256.Sum256([]byte(password))
	return hex.EncodeToString(h[:])
}
