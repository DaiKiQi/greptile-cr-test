package com.example.dao;

import com.example.config.DatabaseConfig;
import com.example.model.Payment;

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
 * Data access object for Payment entities.
 */
public class PaymentDao {

    private static final Logger logger = Logger.getLogger(PaymentDao.class.getName());

    private static final String INSERT_PAYMENT =
            "INSERT INTO payments (payment_id, order_id, user_id, amount, fee, refunded_amount, " +
            "status, method, transaction_ref, created_at, completed_at, retry_count) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

    private static final String SELECT_BY_ID =
            "SELECT payment_id, order_id, user_id, amount, fee, refunded_amount, " +
            "status, method, transaction_ref, created_at, completed_at, retry_count " +
            "FROM payments WHERE payment_id = ?";

    private static final String SELECT_BY_ORDER =
            "SELECT payment_id, order_id, user_id, amount, fee, refunded_amount, " +
            "status, method, transaction_ref, created_at, completed_at, retry_count " +
            "FROM payments WHERE order_id = ?";

    private static final String UPDATE_STATUS =
            "UPDATE payments SET status = ?, completed_at = ? WHERE payment_id = ?";

    private static final String UPDATE_REFUNDED_AMOUNT =
            "UPDATE payments SET refunded_amount = ?, status = ? WHERE payment_id = ?";

    private static final String DEDUCT_BALANCE =
            "UPDATE user_accounts SET balance = balance - ? WHERE user_id = ?";

    /**
     * Inserts a new payment record.
     */
    public void insertPayment(Payment payment) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(INSERT_PAYMENT)) {

            ps.setString(1, payment.getPaymentId());
            ps.setString(2, payment.getOrderId());
            ps.setString(3, payment.getUserId());
            ps.setBigDecimal(4, payment.getAmount());
            ps.setBigDecimal(5, payment.getFee());
            ps.setBigDecimal(6, payment.getRefundedAmount());
            ps.setString(7, payment.getStatus().name());
            ps.setString(8, payment.getMethod() != null ? payment.getMethod().name() : null);
            ps.setString(9, payment.getTransactionRef());
            ps.setTimestamp(10, Timestamp.valueOf(payment.getCreatedAt()));
            ps.setTimestamp(11, payment.getCompletedAt() != null ?
                    Timestamp.valueOf(payment.getCompletedAt()) : null);
            ps.setInt(12, payment.getRetryCount());
            ps.executeUpdate();

            logger.info("Payment inserted: " + payment.getPaymentId());
        }
    }

    /**
     * Retrieves a payment by ID. Returns null if not found.
     */
    public Payment getPaymentById(String paymentId) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_ID)) {

            ps.setString(1, paymentId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapResultSetToPayment(rs);
                }
            }
        }
        return null;
    }

    /**
     * Retrieves a payment by order ID.
     */
    public Payment getPaymentByOrderId(String orderId) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_ORDER)) {

            ps.setString(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapResultSetToPayment(rs);
                }
            }
        }
        return null;
    }

    /**
     * Updates payment status and completion timestamp.
     */
    public boolean updateStatus(String paymentId, Payment.Status newStatus) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(UPDATE_STATUS)) {

            ps.setString(1, newStatus.name());
            ps.setTimestamp(2, Timestamp.valueOf(LocalDateTime.now()));
            ps.setString(3, paymentId);
            int rows = ps.executeUpdate();
            if (rows > 0) {
                logger.info("Payment " + paymentId + " status updated to " + newStatus);
            }
            return rows > 0;
        }
    }

    /**
     * Updates payment status using an existing connection (for transactions).
     */
    public boolean updateStatus(Connection conn, String paymentId, Payment.Status newStatus) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(UPDATE_STATUS)) {
            ps.setString(1, newStatus.name());
            ps.setTimestamp(2, Timestamp.valueOf(LocalDateTime.now()));
            ps.setString(3, paymentId);
            return ps.executeUpdate() > 0;
        }
    }

    /**
     * Updates the refunded amount and status of a payment.
     */
    public boolean updateRefundedAmount(String paymentId, BigDecimal refundedAmount,
                                         Payment.Status status) throws SQLException {
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(UPDATE_REFUNDED_AMOUNT)) {

            ps.setBigDecimal(1, refundedAmount);
            ps.setString(2, status.name());
            ps.setString(3, paymentId);
            return ps.executeUpdate() > 0;
        }
    }

    /**
     * Updates refunded amount using an existing connection (for transactions).
     */
    public boolean updateRefundedAmount(Connection conn, String paymentId,
                                         BigDecimal refundedAmount,
                                         Payment.Status status) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(UPDATE_REFUNDED_AMOUNT)) {
            ps.setBigDecimal(1, refundedAmount);
            ps.setString(2, status.name());
            ps.setString(3, paymentId);
            return ps.executeUpdate() > 0;
        }
    }

    /**
     * Deducts balance from user account using an existing connection (for transactions).
     */
    public boolean deductBalance(Connection conn, String userId, BigDecimal amount) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(DEDUCT_BALANCE)) {
            ps.setBigDecimal(1, amount);
            ps.setString(2, userId);
            return ps.executeUpdate() > 0;
        }
    }

    /**
     * Retrieves all payments with a given status.
     */
    public List<Payment> getPaymentsByStatus(Payment.Status status) throws SQLException {
        String sql = "SELECT payment_id, order_id, user_id, amount, fee, refunded_amount, " +
                "status, method, transaction_ref, created_at, completed_at, retry_count " +
                "FROM payments WHERE status = ?";
        List<Payment> payments = new ArrayList<>();
        try (Connection conn = DatabaseConfig.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, status.name());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    payments.add(mapResultSetToPayment(rs));
                }
            }
        }
        return payments;
    }

    private Payment mapResultSetToPayment(ResultSet rs) throws SQLException {
        Payment payment = new Payment();
        payment.setPaymentId(rs.getString("payment_id"));
        payment.setOrderId(rs.getString("order_id"));
        payment.setUserId(rs.getString("user_id"));
        payment.setAmount(rs.getBigDecimal("amount"));
        payment.setFee(rs.getBigDecimal("fee"));
        payment.setRefundedAmount(rs.getBigDecimal("refunded_amount"));
        payment.setStatus(Payment.Status.valueOf(rs.getString("status")));

        String method = rs.getString("method");
        if (method != null) {
            payment.setMethod(Payment.Method.valueOf(method));
        }

        payment.setTransactionRef(rs.getString("transaction_ref"));

        Timestamp created = rs.getTimestamp("created_at");
        if (created != null) {
            payment.setCreatedAt(created.toLocalDateTime());
        }
        Timestamp completed = rs.getTimestamp("completed_at");
        if (completed != null) {
            payment.setCompletedAt(completed.toLocalDateTime());
        }
        payment.setRetryCount(rs.getInt("retry_count"));
        return payment;
    }
}
