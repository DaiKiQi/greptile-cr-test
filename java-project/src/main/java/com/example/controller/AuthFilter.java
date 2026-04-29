package com.example.controller;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Authentication filter that validates request tokens.
 * Simulates a servlet filter pattern without actual servlet dependency.
 */
public class AuthFilter {

    private static final Logger logger = Logger.getLogger(AuthFilter.class.getName());

    private static final String TOKEN_PREFIX = "Bearer ";
    private static final long TOKEN_EXPIRY_MS = 3600_000; // 1 hour

    /** In-memory token store: token -> TokenInfo */
    private final Map<String, TokenInfo> tokenStore = new ConcurrentHashMap<>();

    /**
     * Validates the authorization header and returns the authenticated user ID.
     *
     * @param authorizationHeader the Authorization header value
     * @return the authenticated user ID, or null if invalid
     */
    public String authenticate(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith(TOKEN_PREFIX)) {
            logger.warning("Missing or malformed authorization header");
            return null;
        }

        String token = authorizationHeader.substring(TOKEN_PREFIX.length()).trim();
        if (token.isEmpty()) {
            logger.warning("Empty token");
            return null;
        }

        TokenInfo info = tokenStore.get(token);
        if (info == null) {
            logger.warning("Unknown token");
            return null;
        }

        if (System.currentTimeMillis() > info.expiresAt) {
            tokenStore.remove(token);
            logger.warning("Expired token for user: " + info.userId);
            return null;
        }

        return info.userId;
    }

    /**
     * Issues a new authentication token for a user.
     *
     * @param userId the user ID
     * @return the generated token
     */
    public String issueToken(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("User ID must not be null or empty");
        }

        String token = generateToken(userId);
        long expiresAt = System.currentTimeMillis() + TOKEN_EXPIRY_MS;
        tokenStore.put(token, new TokenInfo(userId, expiresAt));

        logger.info("Token issued for user: " + userId);
        return token;
    }

    /**
     * Revokes a token.
     */
    public void revokeToken(String token) {
        if (token != null) {
            TokenInfo removed = tokenStore.remove(token);
            if (removed != null) {
                logger.info("Token revoked for user: " + removed.userId);
            }
        }
    }

    /**
     * Revokes all tokens for a user.
     */
    public void revokeAllTokens(String userId) {
        tokenStore.entrySet().removeIf(entry -> entry.getValue().userId.equals(userId));
        logger.info("All tokens revoked for user: " + userId);
    }

    /**
     * Cleans up expired tokens.
     */
    public void cleanupExpiredTokens() {
        long now = System.currentTimeMillis();
        int removed = 0;
        var iterator = tokenStore.entrySet().iterator();
        while (iterator.hasNext()) {
            if (iterator.next().getValue().expiresAt < now) {
                iterator.remove();
                removed++;
            }
        }
        if (removed > 0) {
            logger.info("Cleaned up " + removed + " expired tokens");
        }
    }

    private String generateToken(String userId) {
        try {
            String raw = userId + ":" + System.currentTimeMillis() + ":" + Math.random();
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 not available", e);
        }
    }

    /**
     * Holds token metadata.
     */
    private static class TokenInfo {
        final String userId;
        final long expiresAt;

        TokenInfo(String userId, long expiresAt) {
            this.userId = userId;
            this.expiresAt = expiresAt;
        }
    }
}
