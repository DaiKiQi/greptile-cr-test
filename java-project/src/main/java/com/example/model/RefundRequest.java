package com.example.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Represents a refund request submitted by a user or triggered by the system.
 */
public class RefundRequest {

    public enum RefundStatus {
        PENDING,
        APPROVED,
        PROCESSING,
        COMPLETED,
        REJECTED
    }

    public enum RefundReason {
        CUSTOMER_REQUEST,
        DUPLICATE_CHARGE,
        PRODUCT_DEFECTIVE,
        ORDER_CANCELLED,
        SYSTEM_ERROR
    }

    private String refundId;
    private String orderId;
    private String paymentId;
    private String userId;
    private BigDecimal refundAmount;
    private RefundStatus status;
    private RefundReason reason;
    private String description;
    private String approvedBy;
    private LocalDateTime createdAt;
    private LocalDateTime processedAt;

    public RefundRequest() {
        this.status = RefundStatus.PENDING;
        this.createdAt = LocalDateTime.now();
    }

    public RefundRequest(String refundId, String orderId, String paymentId, BigDecimal refundAmount) {
        this();
        this.refundId = refundId;
        this.orderId = orderId;
        this.paymentId = paymentId;
        this.refundAmount = refundAmount;
    }

    public String getRefundId() {
        return refundId;
    }

    public void setRefundId(String refundId) {
        this.refundId = refundId;
    }

    public String getOrderId() {
        return orderId;
    }

    public void setOrderId(String orderId) {
        this.orderId = orderId;
    }

    public String getPaymentId() {
        return paymentId;
    }

    public void setPaymentId(String paymentId) {
        this.paymentId = paymentId;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public BigDecimal getRefundAmount() {
        return refundAmount;
    }

    public void setRefundAmount(BigDecimal refundAmount) {
        this.refundAmount = refundAmount;
    }

    public RefundStatus getStatus() {
        return status;
    }

    public void setStatus(RefundStatus status) {
        this.status = status;
    }

    public RefundReason getReason() {
        return reason;
    }

    public void setReason(RefundReason reason) {
        this.reason = reason;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getApprovedBy() {
        return approvedBy;
    }

    public void setApprovedBy(String approvedBy) {
        this.approvedBy = approvedBy;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getProcessedAt() {
        return processedAt;
    }

    public void setProcessedAt(LocalDateTime processedAt) {
        this.processedAt = processedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        RefundRequest that = (RefundRequest) o;
        return Objects.equals(refundId, that.refundId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(refundId);
    }

    @Override
    public String toString() {
        return "RefundRequest{" +
                "refundId='" + refundId + '\'' +
                ", orderId='" + orderId + '\'' +
                ", refundAmount=" + refundAmount +
                ", status=" + status +
                ", reason=" + reason +
                '}';
    }
}
