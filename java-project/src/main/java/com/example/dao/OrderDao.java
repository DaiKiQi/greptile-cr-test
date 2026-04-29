package com.example.dao;

import com.example.config.DatabaseConfig;
import com.example.model.Order;
import com.example.model.Order.OrderItem;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Data access object for Order entities.
 * Uses JDBC with PreparedStatement for parameterized queries.
 */
public class OrderDao {

    private static final Logger logger = Logger.getLogger(OrderDao.class.getName());

    private static final String INSERT_ORDER =
            "INSERT INTO orders (order_id, user_id, total_amount, status, shipping_address, note, created_at, updated_at) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";

    private static final String INSERT_ORDER_ITEM =
            "INSERT INTO order_items (order_id, product_id, product_name, unit_price, quantity) " +
            "VALUES (?, ?, ?, ?, ?)";

    private static final String SELECT_BY_ID =
            "SELECT order_id, user_id, total_amount, status, shipping_address, note, created_at, updated_at " +
            "FROM orders WHERE order_id = ?";

    private static final String SELECT_ITEMS_BY_ORDER =
            "SELECT product_id, product_name, unit_price, quantity FROM order_items WHERE order_id = ?";

    private static final String SELECT_BY_USER =
            "SELECT order_id, user_id, total_amount, status, shipping_address, note, created_at, updated_at " +
            "FROM orders WHERE user_id = ? ORDER BY created_at DESC";

    private static final String UPDATE_STATUS =
            "UPDATE orders SET status = ?, updated_at = ? WHERE order_id = ?";

    private static final String DELETE_ORDER =
            "DELETE FROM orders WHERE order_id = ?";

    private static final String SELECT_BY_STATUS =
            "SELECT order_id, user_id, total_amount, status, shipping_address, note, created_at, updated_at " +
            "FROM orders WHERE status = ? ORDER BY created_at DESC LIMIT ? OFFSET ?";

    /**
     * Inserts a new order along with its items in a single transaction.
     */
    public void insertOrder(Order order) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement ps = conn.prepareStatement(INSERT_ORDER)) {
                    ps.setString(1, order.getOrderId());
                    ps.setString(2, order.getUserId());
                    ps.setBigDecimal(3, order.getTotalAmount());
                    ps.setString(4, order.getStatus().name());
                    ps.setString(5, order.getShippingAddress());
                    ps.setString(6, order.getNote());
                    ps.setTimestamp(7, Timestamp.valueOf(order.getCreatedAt()));
                    ps.setTimestamp(8, Timestamp.valueOf(order.getUpdatedAt()));
                    ps.executeUpdate();
                }

                for (OrderItem item : order.getItems()) {
                    try (PreparedStatement ps = conn.prepareStatement(INSERT_ORDER_ITEM)) {
                        ps.setString(1, order.getOrderId());
                        ps.setString(2, item.getProductId());
                        ps.setString(3, item.getProductName());
                        ps.setBigDecimal(4, item.getUnitPrice());
                        ps.setInt(5, item.getQuantity());
                        ps.executeUpdate();
                    }
                }

                conn.commit();
                logger.info("Order inserted: " + order.getOrderId());
            } catch (SQLException e) {
                conn.rollback();
                logger.log(Level.SEVERE, "Failed to insert order: " + order.getOrderId(), e);
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    /**
     * Retrieves an order by ID. Returns null if not found.
     */
    public Order getOrderById(String orderId) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_ID)) {

            ps.setString(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Order order = mapResultSetToOrder(rs);
                    order.setItems(getOrderItems(orderId));
                    return order;
                }
            }
        }
        return null;
    }

    /**
     * Retrieves all items for a given order.
     */
    public List<OrderItem> getOrderItems(String orderId) throws SQLException {
        List<OrderItem> items = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_ITEMS_BY_ORDER)) {

            ps.setString(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    OrderItem item = new OrderItem(
                            rs.getString("product_id"),
                            rs.getString("product_name"),
                            rs.getBigDecimal("unit_price"),
                            rs.getInt("quantity")
                    );
                    items.add(item);
                }
            }
        }
        return items;
    }

    /**
     * Retrieves orders by user ID.
     */
    public List<Order> getOrdersByUserId(String userId) throws SQLException {
        List<Order> orders = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_USER)) {

            ps.setString(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    orders.add(mapResultSetToOrder(rs));
                }
            }
        }
        return orders;
    }

    /**
     * Updates the status of an order.
     */
    public boolean updateStatus(String orderId, Order.Status newStatus) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(UPDATE_STATUS)) {

            ps.setString(1, newStatus.name());
            ps.setTimestamp(2, Timestamp.valueOf(LocalDateTime.now()));
            ps.setString(3, orderId);
            int rows = ps.executeUpdate();
            if (rows > 0) {
                logger.info("Order " + orderId + " status updated to " + newStatus);
            }
            return rows > 0;
        }
    }

    /**
     * Updates the status of an order using an existing connection (for transactions).
     */
    public boolean updateStatus(Connection conn, String orderId, Order.Status newStatus) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(UPDATE_STATUS)) {
            ps.setString(1, newStatus.name());
            ps.setTimestamp(2, Timestamp.valueOf(LocalDateTime.now()));
            ps.setString(3, orderId);
            int rows = ps.executeUpdate();
            return rows > 0;
        }
    }

    /**
     * Retrieves orders by status with pagination.
     */
    public List<Order> getOrdersByStatus(Order.Status status, int limit, int offset) throws SQLException {
        List<Order> orders = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_STATUS)) {

            ps.setString(1, status.name());
            ps.setInt(2, limit);
            ps.setInt(3, offset);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    orders.add(mapResultSetToOrder(rs));
                }
            }
        }
        return orders;
    }

    /**
     * Deletes an order by ID.
     */
    public boolean deleteOrder(String orderId) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(DELETE_ORDER)) {

            ps.setString(1, orderId);
            return ps.executeUpdate() > 0;
        }
    }

    /**
     * Counts total orders for a given user.
     */
    public int countOrdersByUser(String userId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM orders WHERE user_id = ?";
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        }
        return 0;
    }

    private Order mapResultSetToOrder(ResultSet rs) throws SQLException {
        Order order = new Order();
        order.setOrderId(rs.getString("order_id"));
        order.setUserId(rs.getString("user_id"));
        order.setTotalAmount(rs.getBigDecimal("total_amount"));
        order.setStatus(Order.Status.valueOf(rs.getString("status")));
        order.setShippingAddress(rs.getString("shipping_address"));
        order.setNote(rs.getString("note"));

        Timestamp created = rs.getTimestamp("created_at");
        if (created != null) {
            order.setCreatedAt(created.toLocalDateTime());
        }
        Timestamp updated = rs.getTimestamp("updated_at");
        if (updated != null) {
            order.setUpdatedAt(updated.toLocalDateTime());
        }
        return order;
    }
}
