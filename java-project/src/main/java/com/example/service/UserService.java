package com.example.service;

import com.example.dao.UserDao;
import com.example.model.User;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.util.Base64;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Service layer for user management.
 */
public class UserService {

    private static final Logger logger = Logger.getLogger(UserService.class.getName());

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final int MAX_USERNAME_LENGTH = 50;

    private final UserDao userDao;

    public UserService(UserDao userDao) {
        this.userDao = userDao;
    }

    /**
     * Registers a new user with validation.
     */
    public User registerUser(String username, String email, String password) throws SQLException {
        validateUsername(username);
        validateEmail(email);
        validatePassword(password);

        // Check for duplicates
        if (userDao.getUserByUsername(username) != null) {
            throw new IllegalArgumentException("Username already taken: " + username);
        }
        if (userDao.getUserByEmail(email) != null) {
            throw new IllegalArgumentException("Email already registered: " + email);
        }

        User user = new User(generateUserId(), username, email);
        user.setPasswordHash(hashPassword(password));
        user.setRole(User.Role.CUSTOMER);
        user.setAccountStatus(User.AccountStatus.ACTIVE);
        user.setBalance(BigDecimal.ZERO);

        userDao.insertUser(user);
        logger.info("User registered: " + user.getUserId());
        return user;
    }

    /**
     * Authenticates a user by username and password.
     * Returns the user if authentication succeeds, null otherwise.
     */
    public User authenticate(String username, String password) throws SQLException {
        if (username == null || password == null) {
            return null;
        }

        User user = userDao.getUserByUsername(username);
        if (user == null) {
            logger.warning("Authentication failed: user not found: " + username);
            return null;
        }

        if (!user.isActive()) {
            logger.warning("Authentication failed: user not active: " + username);
            return null;
        }

        String hashedInput = hashPassword(password);
        if (!hashedInput.equals(user.getPasswordHash())) {
            logger.warning("Authentication failed: wrong password for: " + username);
            return null;
        }

        userDao.updateLastLogin(user.getUserId());
        logger.info("User authenticated: " + username);
        return user;
    }

    /**
     * Checks if a user is active.
     */
    public boolean isActiveUser(String userId) throws SQLException {
        if (userId == null || userId.isBlank()) {
            return false;
        }
        User user = userDao.getUserById(userId);
        return user != null && user.isActive();
    }

    /**
     * Retrieves a user by ID.
     */
    public User getUser(String userId) throws SQLException {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("User ID must not be null or empty");
        }
        User user = userDao.getUserById(userId);
        if (user == null) {
            throw new IllegalArgumentException("User not found: " + userId);
        }
        return user;
    }

    /**
     * Suspends a user account.
     */
    public void suspendUser(String userId) throws SQLException {
        User user = getUser(userId);
        if (user.getAccountStatus() == User.AccountStatus.SUSPENDED) {
            logger.info("User already suspended: " + userId);
            return;
        }
        userDao.updateAccountStatus(userId, User.AccountStatus.SUSPENDED);
        logger.info("User suspended: " + userId);
    }

    /**
     * Reactivates a suspended user account.
     */
    public void reactivateUser(String userId) throws SQLException {
        User user = getUser(userId);
        if (user.getAccountStatus() != User.AccountStatus.SUSPENDED) {
            throw new IllegalStateException("User is not suspended: " + userId);
        }
        userDao.updateAccountStatus(userId, User.AccountStatus.ACTIVE);
        logger.info("User reactivated: " + userId);
    }

    private void validateUsername(String username) {
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("Username must not be empty");
        }
        if (username.length() > MAX_USERNAME_LENGTH) {
            throw new IllegalArgumentException(
                    "Username must not exceed " + MAX_USERNAME_LENGTH + " characters");
        }
    }

    private void validateEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Email must not be empty");
        }
        if (!EMAIL_PATTERN.matcher(email).matches()) {
            throw new IllegalArgumentException("Invalid email format: " + email);
        }
    }

    private void validatePassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException(
                    "Password must be at least " + MIN_PASSWORD_LENGTH + " characters");
        }
    }

    /**
     * Hashes a password using SHA-256.
     * In production, use bcrypt or Argon2.
     */
    private String hashPassword(String password) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(password.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 not available", e);
        }
    }

    private String generateUserId() {
        return "USR-" + java.util.UUID.randomUUID().toString().substring(0, 12).toUpperCase();
    }
}
