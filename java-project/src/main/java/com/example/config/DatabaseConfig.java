package com.example.config;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.logging.Logger;

/**
 * Database configuration and connection management.
 * In production, this would use a connection pool like HikariCP.
 */
public class DatabaseConfig {

    private static final Logger logger = Logger.getLogger(DatabaseConfig.class.getName());

    private static String jdbcUrl;
    private static String username;
    private static String password;

    static {
        loadConfiguration();
    }

    /**
     * Loads database configuration from AppConfig.
     */
    private static void loadConfiguration() {
        AppConfig config = AppConfig.getInstance();
        jdbcUrl = config.get("db.url", "jdbc:postgresql://localhost:5432/payment_db");
        username = config.get("db.username", "app_user");
        password = config.get("db.password", System.getenv("DB_PASSWORD"));

        if (password == null || password.isEmpty()) {
            logger.warning("Database password not set. Set DB_PASSWORD environment variable.");
        }

        logger.info("Database configured: " + jdbcUrl);
    }

    /**
     * Returns a new database connection.
     * In production, this should use a connection pool.
     *
     * @return a new connection
     * @throws SQLException if connection fails
     */
    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, username, password);
    }

    /**
     * Returns the configured JDBC URL.
     */
    public static String getJdbcUrl() {
        return jdbcUrl;
    }

    /**
     * Returns the configured username.
     */
    public static String getUsername() {
        return username;
    }

    /**
     * Overrides connection parameters (for testing).
     */
    public static void configure(String url, String user, String pass) {
        jdbcUrl = url;
        username = user;
        password = pass;
        logger.info("Database reconfigured: " + url);
    }
}
