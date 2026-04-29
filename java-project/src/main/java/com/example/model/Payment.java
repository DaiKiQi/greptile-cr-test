package com.example.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Represents a payment transaction.
 */
public class Payment {

    public enum Status {
        PENDING,
        PROCESSING,
        COMPLETED,
        FAILED,
        REFUNDED,
        PARTIALLY_REFUNDED
    }

    public enum Method {
        CREDIT_CARD,
        DEBIT_CARD,
        BANK_TRANSFER,
        ALIPAY,
        WECHAT_PAY
    }

    private String paymentId;
    private String orderId;
    private String userId;
    private BigDecimal amount;
    private BigDecimal fee;
    private BigDecimal refundedAmount;
    private Status status;
    private Method method;
    private String transactionRef;
    private LocalDateTime createdAt;
    private LocalDateTime completedAt;
    private int retryCount;

    public Payment() {
        this.status = Status.PENDING;
        this.refundedAmount = BigDecimal.ZERO;
        this.fee = BigDecimal.ZERO;
        this.createdAt = LocalDateTime.now();
        this.retryCount = 0;
    }

    public Payment(String paymentId, String orderId, BigDecimal amount) {
        this();
        this.paymentId = paymentId;
        this.orderId = orderId;
        this.amount = amount;
    }

    public String getPaymentId() {
        return paymentId;
    }

    public void setPaymentId(String paymentId) {
        this.paymentId = paymentId;
    }

    public String getOrderId() {
        return orderId;
    }

    public void setOrderId(String orderId) {
        this.orderId = orderId;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public BigDecimal getFee() {
        return fee;
    }

    public void setFee(BigDecimal fee) {
        this.fee = fee;
    }

    public BigDecimal getRefundedAmount() {
        return refundedAmount;
    }

    public void setRefundedAmount(BigDecimal refundedAmount) {
        this.refundedAmount = refundedAmount;
    }

    public Status getStatus() {
        return status;
    }

    public void setStatus(Status status) {
        this.status = status;
    }

    public Method getMethod() {
        return method;
    }

    public void setMethod(Method method) {
        this.method = method;
    }

    public String getTransactionRef() {
        return transactionRef;
    }

    public void setTransactionRef(String transactionRef) {
        this.transactionRef = transactionRef;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(LocalDateTime completedAt) {
        this.completedAt = completedAt;
    }

    public int getRetryCount() {
        return retryCount;
    }

    public void setRetryCount(int retryCount) {
        this.retryCount = retryCount;
    }

    /**
     * Calculates the net amount after fee deduction using BigDecimal.
     */
    public BigDecimal getNetAmount() {
        if (amount == null) {
            return BigDecimal.ZERO;
        }
        return amount.subtract(fee != null ? fee : BigDecimal.ZERO);
    }

    /**
     * Checks whether this payment is eligible for refund.
     */
    public boolean isRefundable() {
        return status == Status.COMPLETED &&
                amount.subtract(refundedAmount).compareTo(BigDecimal.ZERO) > 0;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Payment payment = (Payment) o;
        return Objects.equals(paymentId, payment.paymentId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(paymentId);
    }

    @Override
    public String toString() {
        return "Payment{" +
                "paymentId='" + paymentId + '\'' +
                ", orderId='" + orderId + '\'' +
                ", amount=" + amount +
                ", fee=" + fee +
                ", status=" + status +
                ", method=" + method +
                '}';
    }
}
