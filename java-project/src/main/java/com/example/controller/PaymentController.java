package com.example.controller;

import com.example.model.Payment;
import com.example.service.PaymentService;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * REST-style controller for payment operations.
 */
public class PaymentController {

    private static final Logger logger = Logger.getLogger(PaymentController.class.getName());

    private final PaymentService paymentService;
    private final AuthFilter authFilter;

    public PaymentController(PaymentService paymentService, AuthFilter authFilter) {
        this.paymentService = paymentService;
        this.authFilter = authFilter;
    }

    /**
     * POST /api/payments - Processes a payment.
     */
    public Map<String, Object> processPayment(String authHeader, Map<String, Object> requestBody) {
        String userId = authFilter.authenticate(authHeader);
        if (userId == null) {
            return buildResponse(401, "Unauthorized: invalid or expired token");
        }

        try {
            String orderId = (String) requestBody.get("orderId");
            String amountStr = (String) requestBody.get("amount");
            String methodStr = (String) requestBody.get("method");

            if (orderId == null || amountStr == null || methodStr == null) {
                return buildResponse(400, "Missing required fields: orderId, amount, method");
            }

            BigDecimal amount = new BigDecimal(amountStr);
            Payment.Method method = Payment.Method.valueOf(methodStr.toUpperCase());

            Payment payment = paymentService.processPayment(orderId, amount, method);

            Map<String, Object> data = new HashMap<>();
            data.put("paymentId", payment.getPaymentId());
            data.put("status", payment.getStatus().name());
            data.put("amount", payment.getAmount().toPlainString());
            data.put("fee", payment.getFee().toPlainString());
            data.put("transactionRef", payment.getTransactionRef());
            return buildResponse(201, "Payment processed", data);

        } catch (IllegalArgumentException e) {
            return buildResponse(400, e.getMessage());
        } catch (IllegalStateException e) {
            return buildResponse(409, e.getMessage());
        } catch (RuntimeException e) {
            return buildResponse(502, "Payment gateway error: " + e.getMessage());
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Database error processing payment", e);
            return buildResponse(500, "Internal server error");
        }
    }

    /**
     * GET /api/payments/{paymentId} - Retrieves payment details.
     */
    public Map<String, Object> getPayment(String authHeader, String paymentId) {
        String userId = authFilter.authenticate(authHeader);
        if (userId == null) {
            return buildResponse(401, "Unauthorized: invalid or expired token");
        }

        try {
            Payment payment = paymentService.getPayment(paymentId);

            // Verify the requesting user owns this payment
            if (!payment.getUserId().equals(userId)) {
                return buildResponse(403, "Forbidden: you do not own this payment");
            }

            Map<String, Object> data = paymentToMap(payment);
            return buildResponse(200, "OK", data);

        } catch (IllegalArgumentException e) {
            return buildResponse(404, "Payment not found: " + paymentId);
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Database error fetching payment: " + paymentId, e);
            return buildResponse(500, "Internal server error");
        }
    }

    /**
     * POST /api/payments/{paymentId}/refund - Refunds a payment.
     */
    public Map<String, Object> refundPayment(String authHeader, String paymentId) {
        String userId = authFilter.authenticate(authHeader);
        if (userId == null) {
            return buildResponse(401, "Unauthorized: invalid or expired token");
        }

        try {
            Payment payment = paymentService.refundPayment(paymentId);

            Map<String, Object> data = new HashMap<>();
            data.put("paymentId", payment.getPaymentId());
            data.put("status", payment.getStatus().name());
            data.put("refundedAmount", payment.getRefundedAmount().toPlainString());
            return buildResponse(200, "Payment refunded", data);

        } catch (IllegalArgumentException e) {
            return buildResponse(404, e.getMessage());
        } catch (IllegalStateException e) {
            return buildResponse(409, e.getMessage());
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Database error refunding payment: " + paymentId, e);
            return buildResponse(500, "Internal server error");
        }
    }

    private Map<String, Object> paymentToMap(Payment payment) {
        Map<String, Object> map = new HashMap<>();
        map.put("paymentId", payment.getPaymentId());
        map.put("orderId", payment.getOrderId());
        map.put("amount", payment.getAmount().toPlainString());
        map.put("fee", payment.getFee().toPlainString());
        map.put("status", payment.getStatus().name());
        map.put("method", payment.getMethod() != null ? payment.getMethod().name() : null);
        map.put("transactionRef", payment.getTransactionRef());
        map.put("createdAt", payment.getCreatedAt().toString());
        return map;
    }

    private Map<String, Object> buildResponse(int statusCode, String message) {
        return buildResponse(statusCode, message, null);
    }

    private Map<String, Object> buildResponse(int statusCode, String message,
                                                Map<String, Object> data) {
        Map<String, Object> response = new HashMap<>();
        response.put("statusCode", statusCode);
        response.put("message", message);
        if (data != null) {
            response.put("data", data);
        }
        return response;
    }
}
