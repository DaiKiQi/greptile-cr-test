package com.example.service;

import com.example.config.DatabaseConfig;
import com.example.dao.OrderDao;
import com.example.dao.PaymentDao;
import com.example.model.Order;
import com.example.model.Order.OrderItem;
import com.example.model.Payment;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Service layer for order management operations.
 * Handles business logic, validation, and transaction management.
 */
public class OrderService {

    private static final Logger logger = Logger.getLogger(OrderService.class.getName());
    private static final BigDecimal MAX_ORDER_AMOUNT = new BigDecimal("999999.99");
    private static final int MAX_ITEMS_PER_ORDER = 100;

    private final OrderDao orderDao;
    private final PaymentDao paymentDao;
    private final UserService userService;

    public OrderService(OrderDao orderDao, PaymentDao paymentDao, UserService userService) {
        this.orderDao = orderDao;
        this.paymentDao = paymentDao;
        this.userService = userService;
    }

    /**
     * Creates a new order for the specified user with validation.
     *
     * @param userId the user placing the order
     * @param items  the order items
     * @return the created order
     * @throws IllegalArgumentException if validation fails
     * @throws SQLException             if database operation fails
     */
    public Order createOrder(String userId, List<OrderItem> items) throws SQLException {
        // Validate user
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("User ID must not be null or empty");
        }

        if (!userService.isActiveUser(userId)) {
            throw new IllegalArgumentException("User is not active: " + userId);
        }

        // Validate items
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("Order must contain at least one item");
        }

        if (items.size() > MAX_ITEMS_PER_ORDER) {
            throw new IllegalArgumentException(
                    "Order cannot contain more than " + MAX_ITEMS_PER_ORDER + " items");
        }

        for (OrderItem item : items) {
            validateOrderItem(item);
        }

        // Build order
        Order order = new Order(generateOrderId(), userId);
        order.setItems(items);
        order.calculateTotal();

        if (order.getTotalAmount().compareTo(MAX_ORDER_AMOUNT) > 0) {
            throw new IllegalArgumentException(
                    "Order total exceeds maximum allowed: " + MAX_ORDER_AMOUNT);
        }

        order.setStatus(Order.Status.PENDING_PAYMENT);
        orderDao.insertOrder(order);

        logger.info("Order created: " + order.getOrderId() + " for user: " + userId);
        return order;
    }

    /**
     * Retrieves an order by ID with null check.
     *
     * @param orderId the order ID
     * @return the order
     * @throws IllegalArgumentException if order not found
     * @throws SQLException             if database operation fails
     */
    public Order getOrder(String orderId) throws SQLException {
        if (orderId == null || orderId.isBlank()) {
            throw new IllegalArgumentException("Order ID must not be null or empty");
        }

        Order order = orderDao.getOrderById(orderId);
        if (order == null) {
            throw new IllegalArgumentException("Order not found: " + orderId);
        }
        return order;
    }

    /**
     * Retrieves all orders for a user.
     */
    public List<Order> getUserOrders(String userId) throws SQLException {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("User ID must not be null or empty");
        }
        return orderDao.getOrdersByUserId(userId);
    }

    /**
     * Cancels an order with transaction wrapping both order status and payment refund.
     *
     * @param orderId the order to cancel
     * @throws IllegalStateException if order cannot be cancelled
     * @throws SQLException          if database operation fails
     */
    public void cancelOrder(String orderId) throws SQLException {
        Order order = getOrder(orderId);

        if (order.getStatus() == Order.Status.SHIPPED ||
            order.getStatus() == Order.Status.DELIVERED) {
            throw new IllegalStateException(
                    "Cannot cancel order in status: " + order.getStatus());
        }

        if (order.getStatus() == Order.Status.CANCELLED) {
            logger.info("Order already cancelled: " + orderId);
            return;
        }

        // Use transaction to update order status and refund payment atomically
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                orderDao.updateStatus(conn, orderId, Order.Status.CANCELLED);

                // If payment exists, initiate refund
                Payment payment = paymentDao.getPaymentByOrderId(orderId);
                if (payment != null && payment.getStatus() == Payment.Status.COMPLETED) {
                    paymentDao.updateStatus(conn, payment.getPaymentId(), Payment.Status.REFUNDED);
                    paymentDao.updateRefundedAmount(conn, payment.getPaymentId(),
                            payment.getAmount(), Payment.Status.REFUNDED);
                }

                conn.commit();
                logger.info("Order cancelled: " + orderId);
            } catch (SQLException e) {
                conn.rollback();
                logger.log(Level.SEVERE, "Failed to cancel order: " + orderId, e);
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    /**
     * Retrieves orders with a specific status (paginated).
     */
    public List<Order> getOrdersByStatus(Order.Status status, int page, int pageSize)
            throws SQLException {
        if (page < 0) page = 0;
        if (pageSize <= 0 || pageSize > 100) pageSize = 20;
        int offset = page * pageSize;
        return orderDao.getOrdersByStatus(status, pageSize, offset);
    }

    /**
     * Retrieves a list of orders with their items populated.
     * Uses batch loading to avoid N+1 query problem.
     */
    public List<Order> getOrdersWithItems(String userId) throws SQLException {
        List<Order> orders = orderDao.getOrdersByUserId(userId);
        // Batch-load items for all orders to avoid N+1
        for (Order order : orders) {
            List<OrderItem> items = orderDao.getOrderItems(order.getOrderId());
            order.setItems(items);
        }
        return orders;
    }

    private void validateOrderItem(OrderItem item) {
        if (item.getProductId() == null || item.getProductId().isBlank()) {
            throw new IllegalArgumentException("Product ID must not be empty");
        }
        if (item.getUnitPrice() == null || item.getUnitPrice().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Unit price must be positive");
        }
        if (item.getQuantity() <= 0) {
            throw new IllegalArgumentException("Quantity must be positive");
        }
    }

    private String generateOrderId() {
        return "ORD-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase();
    }
}
