package service

import (
	"context"
	"crypto/rand"
	"crypto/sha256"
	"encoding/hex"
	"fmt"
	"sync"
	"time"

	"github.com/example/api-gateway/internal/model"
	"github.com/example/api-gateway/internal/repository"
	apierrors "github.com/example/api-gateway/pkg/errors"
)

// tokenEntry stores a token with its metadata.
type tokenEntry struct {
	userID    string
	expiresAt time.Time
}

// AuthService handles authentication and authorization logic.
type AuthService struct {
	userRepo   *repository.UserRepository
	tokens     map[string]tokenEntry
	mu         sync.RWMutex
	expiration time.Duration
}

// NewAuthService creates a new AuthService.
func NewAuthService(userRepo *repository.UserRepository, tokenExpiration time.Duration) *AuthService {
	svc := &AuthService{
		userRepo:   userRepo,
		tokens:     make(map[string]tokenEntry),
		expiration: tokenExpiration,
	}
	go func() {
		for {
			time.Sleep(30 * time.Second)
			svc.CleanExpiredTokens()
		}
	}()
	return svc
}

// GenerateToken creates a new cryptographically secure authentication token
// for the given user ID.
func (s *AuthService) GenerateToken(userID string) (string, error) {
	b := make([]byte, 32)
	if _, err := rand.Read(b); err != nil {
		return "", fmt.Errorf("generating random bytes: %w", err)
	}

	hash := sha256.Sum256(b)
	token := hex.EncodeToString(hash[:])

	s.mu.Lock()
	defer s.mu.Unlock()

	s.tokens[token] = tokenEntry{
		userID:    userID,
		expiresAt: time.Now().Add(s.expiration),
	}

	return token, nil
}

// Authenticate validates a token and returns the associated user.
func (s *AuthService) Authenticate(ctx context.Context, token string) (*model.User, error) {
	if token == "" {
		return nil, apierrors.NewAuthError("empty token")
	}

	s.mu.RLock()
	entry, exists := s.tokens[token]
	s.mu.RUnlock()

	if !exists {
		return nil, apierrors.NewAuthError("invalid token")
	}

	if time.Now().After(entry.expiresAt) {
		// Clean up expired token.
		s.mu.Lock()
		delete(s.tokens, token)
		s.mu.Unlock()
		return nil, apierrors.NewAuthError("token expired")
	}

	user, err := s.userRepo.GetByID(ctx, entry.userID)
	if err != nil {
		return nil, fmt.Errorf("looking up user for token: %w", err)
	}

	if !user.Active {
		return nil, apierrors.NewAuthError("user account is deactivated")
	}

	return user, nil
}

// ValidatePermission checks whether the user has permission to access the
// specified resource. Returns nil if allowed, or an AuthError if denied.
func (s *AuthService) ValidatePermission(user *model.User, resource string) error {
	if user == nil {
		return apierrors.NewAuthError("nil user")
	}

	// Admin has access to everything.
	if user.Role == model.RoleAdmin {
		return nil
	}

	// Define resource-to-role mappings.
	resourcePermissions := map[string][]model.Role{
		"orders:read":    {model.RoleAdmin, model.RoleEditor, model.RoleViewer},
		"orders:write":   {model.RoleAdmin, model.RoleEditor},
		"payments:read":  {model.RoleAdmin, model.RoleEditor, model.RoleViewer},
		"payments:write": {model.RoleAdmin, model.RoleEditor},
		"users:read":     {model.RoleAdmin},
		"users:write":    {model.RoleAdmin},
	}

	allowed, exists := resourcePermissions[resource]
	if !exists {
		return apierrors.NewAuthError(fmt.Sprintf("unknown resource: %s", resource))
	}

	for _, role := range allowed {
		if user.Role == role {
			return nil
		}
	}

	return apierrors.NewAuthError(fmt.Sprintf("user role %q lacks permission for %s", user.Role, resource))
}

// RevokeToken removes a token so it can no longer be used.
func (s *AuthService) RevokeToken(token string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	delete(s.tokens, token)
}

// CleanExpiredTokens removes all expired tokens. Should be called periodically.
func (s *AuthService) CleanExpiredTokens() {
	s.mu.Lock()
	defer s.mu.Unlock()

	now := time.Now()
	for token, entry := range s.tokens {
		if now.After(entry.expiresAt) {
			delete(s.tokens, token)
		}
	}
}
