package com.example.dao;

import com.example.config.DatabaseConfig;
import com.example.model.User;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Data access object for User entities.
 */
public class UserDao {

    private static final Logger logger = Logger.getLogger(UserDao.class.getName());

    private static final String INSERT_USER =
            "INSERT INTO users (user_id, username, email, password_hash, role, account_status, balance, created_at) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";

    private static final String SELECT_BY_ID =
            "SELECT user_id, username, email, password_hash, role, account_status, balance, created_at, last_login_at " +
            "FROM users WHERE user_id = ?";

    private static final String SELECT_BY_USERNAME =
            "SELECT user_id, username, email, password_hash, role, account_status, balance, created_at, last_login_at " +
            "FROM users WHERE username = ?";

    private static final String SELECT_BY_EMAIL =
            "SELECT user_id, username, email, password_hash, role, account_status, balance, created_at, last_login_at " +
            "FROM users WHERE email = ?";

    private static final String UPDATE_BALANCE =
            "UPDATE users SET balance = ? WHERE user_id = ?";

    private static final String UPDATE_LOGIN_TIME =
            "UPDATE users SET last_login_at = ? WHERE user_id = ?";

    private static final String UPDATE_STATUS =
            "UPDATE users SET account_status = ? WHERE user_id = ?";

    /**
     * Inserts a new user record.
     */
    public void insertUser(User user) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(INSERT_USER)) {

            ps.setString(1, user.getUserId());
            ps.setString(2, user.getUsername());
            ps.setString(3, user.getEmail());
            ps.setString(4, user.getPasswordHash());
            ps.setString(5, user.getRole().name());
            ps.setString(6, user.getAccountStatus().name());
            ps.setBigDecimal(7, user.getBalance());
            ps.setTimestamp(8, Timestamp.valueOf(user.getCreatedAt()));
            ps.executeUpdate();

            logger.info("User inserted: " + user.getUserId());
        }
    }

    /**
     * Retrieves a user by ID. Returns null if not found.
     */
    public User getUserById(String userId) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_ID)) {

            ps.setString(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapResultSetToUser(rs);
                }
            }
        }
        return null;
    }

    /**
     * Retrieves a user by username.
     */
    public User getUserByUsername(String username) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_USERNAME)) {

            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapResultSetToUser(rs);
                }
            }
        }
        return null;
    }

    /**
     * Retrieves a user by email address.
     */
    public User getUserByEmail(String email) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_EMAIL)) {

            ps.setString(1, email);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapResultSetToUser(rs);
                }
            }
        }
        return null;
    }

    /**
     * Updates the balance for a user.
     */
    public boolean updateBalance(String userId, BigDecimal newBalance) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(UPDATE_BALANCE)) {

            ps.setBigDecimal(1, newBalance);
            ps.setString(2, userId);
            return ps.executeUpdate() > 0;
        }
    }

    /**
     * Updates last login timestamp.
     */
    public boolean updateLastLogin(String userId) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(UPDATE_LOGIN_TIME)) {

            ps.setTimestamp(1, Timestamp.valueOf(java.time.LocalDateTime.now()));
            ps.setString(2, userId);
            return ps.executeUpdate() > 0;
        }
    }

    /**
     * Updates account status.
     */
    public boolean updateAccountStatus(String userId, User.AccountStatus status) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(UPDATE_STATUS)) {

            ps.setString(1, status.name());
            ps.setString(2, userId);
            return ps.executeUpdate() > 0;
        }
    }

    /**
     * Lists users by role.
     */
    public List<User> getUsersByRole(User.Role role) throws SQLException {
        String sql = "SELECT user_id, username, email, password_hash, role, account_status, balance, created_at, last_login_at " +
                "FROM users WHERE role = ?";
        List<User> users = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, role.name());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    users.add(mapResultSetToUser(rs));
                }
            }
        }
        return users;
    }

    private User mapResultSetToUser(ResultSet rs) throws SQLException {
        User user = new User();
        user.setUserId(rs.getString("user_id"));
        user.setUsername(rs.getString("username"));
        user.setEmail(rs.getString("email"));
        user.setPasswordHash(rs.getString("password_hash"));
        user.setRole(User.Role.valueOf(rs.getString("role")));
        user.setAccountStatus(User.AccountStatus.valueOf(rs.getString("account_status")));
        user.setBalance(rs.getBigDecimal("balance"));

        Timestamp created = rs.getTimestamp("created_at");
        if (created != null) {
            user.setCreatedAt(created.toLocalDateTime());
        }
        Timestamp lastLogin = rs.getTimestamp("last_login_at");
        if (lastLogin != null) {
            user.setLastLoginAt(lastLogin.toLocalDateTime());
        }
        return user;
    }
}
