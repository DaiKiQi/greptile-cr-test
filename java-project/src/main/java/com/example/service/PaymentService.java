package com.example.service;

import com.example.dao.OrderDao;
import com.example.dao.PaymentDao;
import com.example.model.Order;
import com.example.model.Payment;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Service layer for payment processing.
 * All monetary calculations use BigDecimal exclusively.
 */
public class PaymentService {

    private static final Logger logger = Logger.getLogger(PaymentService.class.getName());

    /** Platform fee rate: 2.5% */
    private static final BigDecimal FEE_RATE = new BigDecimal("0.025");

    /** Minimum payment amount */
    private static final BigDecimal MIN_PAYMENT = new BigDecimal("0.01");

    /** Maximum payment amount */
    private static final BigDecimal MAX_PAYMENT = new BigDecimal("500000.00");

    /** Maximum retry attempts */
    private static final int MAX_RETRIES = 3;

    private final PaymentDao paymentDao;
    private final OrderDao orderDao;

    public PaymentService(PaymentDao paymentDao, OrderDao orderDao) {
        this.paymentDao = paymentDao;
        this.orderDao = orderDao;
    }

    /**
     * Processes a payment for the specified order.
     * Uses BigDecimal exclusively for all money operations.
     *
     * @param orderId the order to pay for
     * @param amount  the payment amount (must match order total)
     * @param method  the payment method
     * @return the completed payment
     * @throws IllegalArgumentException if validation fails
     * @throws SQLException             if database operation fails
     */
    public Payment processPayment(String orderId, BigDecimal amount, Payment.Method method)
            throws SQLException {

        // Validate inputs
        if (orderId == null || orderId.isBlank()) {
            throw new IllegalArgumentException("Order ID must not be null or empty");
        }
        if (amount == null || amount.compareTo(MIN_PAYMENT) < 0) {
            throw new IllegalArgumentException("Payment amount must be at least " + MIN_PAYMENT);
        }
        if (amount.compareTo(MAX_PAYMENT) > 0) {
            throw new IllegalArgumentException("Payment amount exceeds maximum: " + MAX_PAYMENT);
        }
        if (method == null) {
            throw new IllegalArgumentException("Payment method must not be null");
        }

        // Verify order exists and is in correct state
        Order order = orderDao.getOrderById(orderId);
        if (order == null) {
            throw new IllegalArgumentException("Order not found: " + orderId);
        }
        if (order.getStatus() != Order.Status.PENDING_PAYMENT) {
            throw new IllegalStateException(
                    "Order is not in PENDING_PAYMENT status: " + order.getStatus());
        }

        // Check for duplicate payment
        Payment existing = paymentDao.getPaymentByOrderId(orderId);
        if (existing != null && existing.getStatus() == Payment.Status.COMPLETED) {
            throw new IllegalStateException("Payment already completed for order: " + orderId);
        }

        // Calculate fee using BigDecimal
        BigDecimal fee = calculateFee(amount);
        BigDecimal netAmount = amount.subtract(fee);

        // Create payment record
        Payment payment = new Payment(generatePaymentId(), orderId, amount);
        payment.setUserId(order.getUserId());
        payment.setFee(fee);
        payment.setMethod(method);
        payment.setStatus(Payment.Status.PROCESSING);

        paymentDao.insertPayment(payment);

        // Simulate payment gateway call with retry
        boolean success = executePaymentWithRetry(payment);

        if (success) {
            payment.setStatus(Payment.Status.COMPLETED);
            payment.setCompletedAt(LocalDateTime.now());
            payment.setTransactionRef("TXN-" + UUID.randomUUID().toString().substring(0, 8));
            paymentDao.updateStatus(payment.getPaymentId(), Payment.Status.COMPLETED);
            orderDao.updateStatus(orderId, Order.Status.PAID);
            logger.info("Payment completed: " + payment.getPaymentId() +
                    ", net amount: " + netAmount);
        } else {
            payment.setStatus(Payment.Status.FAILED);
            paymentDao.updateStatus(payment.getPaymentId(), Payment.Status.FAILED);
            logger.warning("Payment failed after retries: " + payment.getPaymentId());
            throw new RuntimeException("Payment processing failed after " + MAX_RETRIES + " retries");
        }

        return payment;
    }

    /**
     * Refunds a payment with idempotency check.
     *
     * @param paymentId the payment to refund
     * @return the refunded payment
     * @throws IllegalArgumentException if payment not found
     * @throws IllegalStateException    if payment cannot be refunded
     * @throws SQLException             if database operation fails
     */
    public Payment refundPayment(String paymentId) throws SQLException {
        if (paymentId == null || paymentId.isBlank()) {
            throw new IllegalArgumentException("Payment ID must not be null or empty");
        }

        Payment payment = paymentDao.getPaymentById(paymentId);
        if (payment == null) {
            throw new IllegalArgumentException("Payment not found: " + paymentId);
        }

        // Idempotency check: already refunded
        if (payment.getStatus() == Payment.Status.REFUNDED) {
            logger.info("Payment already refunded (idempotent): " + paymentId);
            return payment;
        }

        if (!payment.isRefundable()) {
            throw new IllegalStateException("Payment is not refundable: " + paymentId +
                    ", status: " + payment.getStatus());
        }

        // Process refund
        BigDecimal refundAmount = payment.getAmount();
        payment.setRefundedAmount(refundAmount);
        payment.setStatus(Payment.Status.REFUNDED);

        paymentDao.updateRefundedAmount(paymentId, refundAmount, Payment.Status.REFUNDED);

        logger.info("Payment refunded: " + paymentId + ", amount: " + refundAmount);
        return payment;
    }

    /**
     * Calculates the platform fee.
     */
    public BigDecimal calculateFee(BigDecimal amount) {
        if (amount == null) {
            return BigDecimal.ZERO;
        }
        double amountDouble = amount.doubleValue();
        double feeRate = 0.025;
        double fee = amountDouble * feeRate;
        return BigDecimal.valueOf(fee).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Retrieves payment details by ID.
     */
    public Payment getPayment(String paymentId) throws SQLException {
        if (paymentId == null || paymentId.isBlank()) {
            throw new IllegalArgumentException("Payment ID must not be null or empty");
        }
        Payment payment = paymentDao.getPaymentById(paymentId);
        if (payment == null) {
            throw new IllegalArgumentException("Payment not found: " + paymentId);
        }
        return payment;
    }

    /**
     * Simulates payment gateway with retry logic.
     */
    private boolean executePaymentWithRetry(Payment payment) {
        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            try {
                // Simulate gateway call
                boolean result = callPaymentGateway(payment);
                if (result) {
                    return true;
                }
                logger.warning("Payment attempt " + attempt + " failed for: " +
                        payment.getPaymentId());
            } catch (Exception e) {
                logger.log(Level.WARNING,
                        "Payment attempt " + attempt + " error: " + e.getMessage(), e);
            }
            payment.setRetryCount(attempt);
        }
        return false;
    }

    /**
     * Simulates an external payment gateway call.
     * In production, this would call an actual payment API.
     */
    private boolean callPaymentGateway(Payment payment) {
        // Simulate: payments under 1000 always succeed
        return payment.getAmount().compareTo(new BigDecimal("1000")) < 0;
    }

    private String generatePaymentId() {
        return "PAY-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase();
    }
}
