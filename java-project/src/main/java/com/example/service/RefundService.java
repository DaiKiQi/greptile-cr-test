package com.example.service;

import com.example.config.DatabaseConfig;
import com.example.dao.OrderDao;
import com.example.dao.PaymentDao;
import com.example.model.Order;
import com.example.model.Payment;
import com.example.model.RefundRequest;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Service for processing refunds.
 * Ensures atomic transaction wrapping for multi-table writes.
 */
public class RefundService {

    private static final Logger logger = Logger.getLogger(RefundService.class.getName());

    private final OrderDao orderDao;
    private final PaymentDao paymentDao;

    public RefundService(OrderDao orderDao, PaymentDao paymentDao) {
        this.orderDao = orderDao;
        this.paymentDao = paymentDao;
    }

    /**
     * Processes a single refund for an order.
     * Uses a transaction to ensure order status update and payment refund are atomic.
     *
     * @param orderId the order to refund
     * @return the refund request record
     * @throws IllegalArgumentException if order not found or not refundable
     * @throws SQLException             if database operation fails
     */
    public RefundRequest processRefund(String orderId) throws SQLException {
        if (orderId == null || orderId.isBlank()) {
            throw new IllegalArgumentException("Order ID must not be null or empty");
        }

        Order order = orderDao.getOrderById(orderId);
        if (order == null) {
            throw new IllegalArgumentException("Order not found: " + orderId);
        }

        if (order.getStatus() != Order.Status.PAID &&
            order.getStatus() != Order.Status.SHIPPED) {
            throw new IllegalStateException(
                    "Order cannot be refunded in status: " + order.getStatus());
        }

        Payment payment = paymentDao.getPaymentByOrderId(orderId);
        if (payment == null) {
            throw new IllegalStateException("No payment found for order: " + orderId);
        }

        if (!payment.isRefundable()) {
            throw new IllegalStateException(
                    "Payment is not refundable: " + payment.getPaymentId());
        }

        // Transaction: update order status + refund payment atomically
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                // Update order status to REFUNDED
                orderDao.updateStatus(conn, orderId, Order.Status.REFUNDED);

                // Update payment to refunded
                paymentDao.updateRefundedAmount(conn, payment.getPaymentId(),
                        payment.getAmount(), Payment.Status.REFUNDED);

                // Credit back to user balance
                paymentDao.deductBalance(conn, order.getUserId(),
                        payment.getAmount().negate());

                conn.commit();
                logger.info("Refund processed for order: " + orderId);
            } catch (SQLException e) {
                conn.rollback();
                logger.log(Level.SEVERE, "Failed to process refund for order: " + orderId, e);
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }

        // Build refund request record
        RefundRequest refund = new RefundRequest(
                generateRefundId(), orderId, payment.getPaymentId(), payment.getAmount());
        refund.setUserId(order.getUserId());
        refund.setStatus(RefundRequest.RefundStatus.COMPLETED);
        refund.setReason(RefundRequest.RefundReason.CUSTOMER_REQUEST);
        refund.setProcessedAt(LocalDateTime.now());

        return refund;
    }

    /**
     * Processes batch refunds within a single transaction.
     * All refunds succeed or all fail together.
     *
     * @param orderIds list of order IDs to refund
     * @return list of completed refund requests
     * @throws SQLException if database operation fails
     */
    public List<RefundRequest> batchRefund(List<String> orderIds) throws SQLException {
        if (orderIds == null || orderIds.isEmpty()) {
            throw new IllegalArgumentException("Order ID list must not be empty");
        }

        List<RefundRequest> results = new ArrayList<>();

        // Single transaction for all refunds
        try (Connection conn = DatabaseConfig.getConnection()) {
            conn.setAutoCommit(false);
            try {
                for (String orderId : orderIds) {
                    Order order = orderDao.getOrderById(orderId);
                    if (order == null) {
                        logger.warning("Skipping unknown order in batch: " + orderId);
                        continue;
                    }

                    if (order.getStatus() != Order.Status.PAID &&
                        order.getStatus() != Order.Status.SHIPPED) {
                        logger.warning("Skipping non-refundable order: " + orderId +
                                " (status: " + order.getStatus() + ")");
                        continue;
                    }

                    Payment payment = paymentDao.getPaymentByOrderId(orderId);
                    if (payment == null || !payment.isRefundable()) {
                        logger.warning("Skipping order with no refundable payment: " + orderId);
                        continue;
                    }

                    // Update order status
                    orderDao.updateStatus(conn, orderId, Order.Status.REFUNDED);

                    // Refund payment
                    paymentDao.updateRefundedAmount(conn, payment.getPaymentId(),
                            payment.getAmount(), Payment.Status.REFUNDED);

                    // Credit back to user balance
                    paymentDao.deductBalance(conn, order.getUserId(),
                            payment.getAmount().negate());

                    RefundRequest refund = new RefundRequest(
                            generateRefundId(), orderId, payment.getPaymentId(),
                            payment.getAmount());
                    refund.setUserId(order.getUserId());
                    refund.setStatus(RefundRequest.RefundStatus.COMPLETED);
                    refund.setReason(RefundRequest.RefundReason.CUSTOMER_REQUEST);
                    refund.setProcessedAt(LocalDateTime.now());
                    results.add(refund);
                }

                conn.commit();
                logger.info("Batch refund completed: " + results.size() + " orders processed");
            } catch (SQLException e) {
                conn.rollback();
                logger.log(Level.SEVERE, "Batch refund failed, all rolled back", e);
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }

        return results;
    }

    /**
     * Checks whether an order is eligible for refund.
     */
    public boolean isRefundEligible(String orderId) throws SQLException {
        Order order = orderDao.getOrderById(orderId);
        if (order == null) {
            return false;
        }

        if (order.getStatus() != Order.Status.PAID &&
            order.getStatus() != Order.Status.SHIPPED) {
            return false;
        }

        Payment payment = paymentDao.getPaymentByOrderId(orderId);
        return payment != null && payment.isRefundable();
    }

    private String generateRefundId() {
        return "REF-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase();
    }
}
