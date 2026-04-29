package com.example.config;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;
import java.util.logging.Logger;

/**
 * Application configuration management.
 * Loads configuration from properties file with sensible defaults.
 */
public class AppConfig {

    private static final Logger logger = Logger.getLogger(AppConfig.class.getName());
    private static final String CONFIG_FILE = "application.properties";

    private static volatile AppConfig instance;
    private final Properties properties;

    private AppConfig() {
        this.properties = new Properties();
        loadDefaults();
        loadFromFile();
    }

    /**
     * Returns the singleton instance.
     */
    public static AppConfig getInstance() {
        if (instance == null) {
            synchronized (AppConfig.class) {
                if (instance == null) {
                    instance = new AppConfig();
                }
            }
        }
        return instance;
    }

    /**
     * Retrieves a configuration value by key.
     */
    public String get(String key) {
        return properties.getProperty(key);
    }

    /**
     * Retrieves a configuration value with a default.
     */
    public String get(String key, String defaultValue) {
        return properties.getProperty(key, defaultValue);
    }

    /**
     * Retrieves an integer configuration value.
     */
    public int getInt(String key, int defaultValue) {
        String value = properties.getProperty(key);
        if (value == null) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            logger.warning("Invalid integer config for key '" + key + "': " + value);
            return defaultValue;
        }
    }

    /**
     * Retrieves a boolean configuration value.
     */
    public boolean getBoolean(String key, boolean defaultValue) {
        String value = properties.getProperty(key);
        if (value == null) {
            return defaultValue;
        }
        return Boolean.parseBoolean(value.trim());
    }

    /**
     * Retrieves a long configuration value.
     */
    public long getLong(String key, long defaultValue) {
        String value = properties.getProperty(key);
        if (value == null) {
            return defaultValue;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            logger.warning("Invalid long config for key '" + key + "': " + value);
            return defaultValue;
        }
    }

    private void loadDefaults() {
        properties.setProperty("app.name", "payment-system");
        properties.setProperty("app.version", "1.0.0");
        properties.setProperty("app.env", "development");

        properties.setProperty("server.port", "8080");
        properties.setProperty("server.contextPath", "/api");

        properties.setProperty("db.maxPoolSize", "10");
        properties.setProperty("db.connectionTimeout", "30000");
        properties.setProperty("db.idleTimeout", "600000");

        properties.setProperty("cache.defaultTtl", "300000");
        properties.setProperty("cache.maxEntries", "10000");
        properties.setProperty("cache.cleanupInterval", "60000");

        properties.setProperty("payment.maxRetries", "3");
        properties.setProperty("payment.timeoutMs", "30000");
        properties.setProperty("payment.feeRate", "0.025");

        properties.setProperty("auth.tokenExpiryMs", "3600000");
        properties.setProperty("auth.maxTokensPerUser", "5");
    }

    private void loadFromFile() {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(CONFIG_FILE)) {
            if (is != null) {
                properties.load(is);
                logger.info("Configuration loaded from " + CONFIG_FILE);
            } else {
                logger.info("No " + CONFIG_FILE + " found, using defaults");
            }
        } catch (IOException e) {
            logger.warning("Error loading config file: " + e.getMessage());
        }
    }

    /**
     * Resets the singleton for testing.
     */
    static void resetForTesting() {
        instance = null;
    }
}
