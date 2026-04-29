package com.example.util;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * JSON serialization/deserialization utilities.
 * Minimal implementation without external JSON library dependency.
 */
public final class JsonUtils {

    private static final Logger logger = Logger.getLogger(JsonUtils.class.getName());

    private JsonUtils() {
        // Utility class
    }

    /**
     * Serializes a Map to a JSON string.
     */
    public static String toJson(Map<String, Object> map) {
        if (map == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder();
        sb.append('{');
        boolean first = true;
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append('"').append(escapeJson(entry.getKey())).append('"');
            sb.append(':');
            sb.append(valueToJson(entry.getValue()));
        }
        sb.append('}');
        return sb.toString();
    }

    /**
     * Serializes a List to a JSON array string.
     */
    public static String toJsonArray(List<?> list) {
        if (list == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder();
        sb.append('[');
        boolean first = true;
        for (Object item : list) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append(valueToJson(item));
        }
        sb.append(']');
        return sb.toString();
    }

    /**
     * Parses a simple JSON string to a Map.
     * Handles basic key-value pairs with string, number, boolean, and null values.
     * Not a full JSON parser - adequate for simple config and API responses.
     */
    public static Map<String, Object> parseJson(String json) {
        if (json == null || json.isBlank()) {
            return new HashMap<>();
        }

        json = json.trim();
        if (!json.startsWith("{") || !json.endsWith("}")) {
            throw new IllegalArgumentException("Invalid JSON: must start with { and end with }");
        }

        Map<String, Object> result = new HashMap<>();
        String content = json.substring(1, json.length() - 1).trim();
        if (content.isEmpty()) {
            return result;
        }

        // Simple tokenizer for key-value pairs
        int pos = 0;
        while (pos < content.length()) {
            // Skip whitespace
            while (pos < content.length() && Character.isWhitespace(content.charAt(pos))) {
                pos++;
            }
            if (pos >= content.length()) break;

            // Parse key
            if (content.charAt(pos) != '"') {
                throw new IllegalArgumentException("Expected '\"' at position " + pos);
            }
            int keyStart = pos + 1;
            int keyEnd = content.indexOf('"', keyStart);
            String key = content.substring(keyStart, keyEnd);
            pos = keyEnd + 1;

            // Skip colon
            while (pos < content.length() && content.charAt(pos) != ':') pos++;
            pos++; // skip colon

            // Skip whitespace
            while (pos < content.length() && Character.isWhitespace(content.charAt(pos))) pos++;

            // Parse value
            Object value;
            if (content.charAt(pos) == '"') {
                int valStart = pos + 1;
                int valEnd = content.indexOf('"', valStart);
                value = content.substring(valStart, valEnd);
                pos = valEnd + 1;
            } else if (content.charAt(pos) == 'n') {
                value = null;
                pos += 4; // null
            } else if (content.charAt(pos) == 't') {
                value = true;
                pos += 4; // true
            } else if (content.charAt(pos) == 'f') {
                value = false;
                pos += 5; // false
            } else {
                // Number
                int numStart = pos;
                while (pos < content.length() && content.charAt(pos) != ',' &&
                       content.charAt(pos) != '}' && !Character.isWhitespace(content.charAt(pos))) {
                    pos++;
                }
                String numStr = content.substring(numStart, pos).trim();
                if (numStr.contains(".")) {
                    value = new BigDecimal(numStr);
                } else {
                    value = Long.parseLong(numStr);
                }
            }

            result.put(key, value);

            // Skip comma
            while (pos < content.length() &&
                   (content.charAt(pos) == ',' || Character.isWhitespace(content.charAt(pos)))) {
                pos++;
            }
        }

        return result;
    }

    /**
     * Safely serializes an object to bytes using ObjectOutputStream.
     * Uses a whitelist approach to only allow known safe types.
     */
    public static byte[] serializeObject(Serializable obj) {
        if (obj == null) {
            return new byte[0];
        }

        // Whitelist: only allow known safe types
        if (!isAllowedType(obj.getClass())) {
            throw new SecurityException(
                    "Serialization not allowed for type: " + obj.getClass().getName());
        }

        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ObjectOutputStream oos = new ObjectOutputStream(baos)) {
            oos.writeObject(obj);
            oos.flush();
            return baos.toByteArray();
        } catch (IOException e) {
            logger.log(Level.SEVERE, "Serialization failed", e);
            throw new RuntimeException("Serialization failed", e);
        }
    }

    /**
     * Safely deserializes bytes to an object using ObjectInputStream.
     * Uses a custom ObjectInputStream with class filtering for security.
     */
    public static Object deserializeObject(byte[] data) {
        if (data == null || data.length == 0) {
            return null;
        }

        try (ByteArrayInputStream bais = new ByteArrayInputStream(data);
             ValidatingObjectInputStream ois = new ValidatingObjectInputStream(bais)) {
            return ois.readObject();
        } catch (IOException | ClassNotFoundException e) {
            logger.log(Level.SEVERE, "Deserialization failed", e);
            throw new RuntimeException("Deserialization failed", e);
        }
    }

    private static String valueToJson(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof String) {
            return "\"" + escapeJson((String) value) + "\"";
        }
        if (value instanceof Number || value instanceof Boolean) {
            return value.toString();
        }
        if (value instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> map = (Map<String, Object>) value;
            return toJson(map);
        }
        if (value instanceof List) {
            return toJsonArray((List<?>) value);
        }
        return "\"" + escapeJson(value.toString()) + "\"";
    }

    private static String escapeJson(String str) {
        if (str == null) return "";
        return str.replace("\\", "\\\\")
                  .replace("\"", "\\\"")
                  .replace("\n", "\\n")
                  .replace("\r", "\\r")
                  .replace("\t", "\\t");
    }

    /**
     * Checks if a class is in the allowed deserialization whitelist.
     */
    private static boolean isAllowedType(Class<?> clazz) {
        String name = clazz.getName();
        return name.startsWith("java.lang.") ||
               name.startsWith("java.math.") ||
               name.startsWith("java.util.") ||
               name.startsWith("java.time.") ||
               name.startsWith("com.example.model.");
    }

    /**
     * Custom ObjectInputStream that validates class names before deserialization.
     */
    private static class ValidatingObjectInputStream extends ObjectInputStream {
        ValidatingObjectInputStream(java.io.InputStream in) throws IOException {
            super(in);
        }

        @Override
        protected Class<?> resolveClass(java.io.ObjectStreamClass desc)
                throws IOException, ClassNotFoundException {
            String className = desc.getName();
            if (!isAllowedType(className)) {
                throw new SecurityException(
                        "Deserialization of class not allowed: " + className);
            }
            return super.resolveClass(desc);
        }

        private boolean isAllowedType(String className) {
            return className.startsWith("java.lang.") ||
                   className.startsWith("java.math.") ||
                   className.startsWith("java.util.") ||
                   className.startsWith("java.time.") ||
                   className.startsWith("com.example.model.") ||
                   className.startsWith("["); // arrays
        }
    }
}
