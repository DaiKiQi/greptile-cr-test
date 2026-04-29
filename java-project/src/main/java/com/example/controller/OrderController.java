package com.example.controller;

import com.example.model.Order;
import com.example.model.Order.OrderItem;
import com.example.service.OrderService;
import com.example.util.JsonUtils;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * REST-style controller for order operations.
 * Simulates HTTP request/response handling without actual servlet dependency.
 */
public class OrderController {

    private static final Logger logger = Logger.getLogger(OrderController.class.getName());

    private final OrderService orderService;
    private final AuthFilter authFilter;

    public OrderController(OrderService orderService, AuthFilter authFilter) {
        this.orderService = orderService;
        this.authFilter = authFilter;
    }

    /**
     * POST /api/orders - Creates a new order.
     *
     * @param authHeader     the Authorization header
     * @param requestBody    the JSON request body
     * @return response map with status code and body
     */
    public Map<String, Object> createOrder(String authHeader, Map<String, Object> requestBody) {
        // Authenticate
        String userId = authFilter.authenticate(authHeader);
        if (userId == null) {
            return buildResponse(401, "Unauthorized: invalid or expired token");
        }

        try {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> itemMaps =
                    (List<Map<String, Object>>) requestBody.get("items");

            if (itemMaps == null || itemMaps.isEmpty()) {
                return buildResponse(400, "Request must include items");
            }

            List<OrderItem> items = itemMaps.stream()
                    .map(this::mapToOrderItem)
                    .toList();

            Order order = orderService.createOrder(userId, items);

            Map<String, Object> data = new HashMap<>();
            data.put("orderId", order.getOrderId());
            data.put("status", order.getStatus().name());
            data.put("totalAmount", order.getTotalAmount().toPlainString());
            data.put("createdAt", order.getCreatedAt().toString());
            return buildResponse(201, "Order created", data);

        } catch (IllegalArgumentException e) {
            return buildResponse(400, e.getMessage());
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Database error creating order", e);
            return buildResponse(500, "Internal server error");
        }
    }

    /**
     * GET /api/orders/{orderId} - Retrieves an order.
     */
    public Map<String, Object> getOrder(String authHeader, String orderId) {
        String userId = authFilter.authenticate(authHeader);
        if (userId == null) {
            return buildResponse(401, "Unauthorized: invalid or expired token");
        }

        try {
            Order order = orderService.getOrder(orderId);

            // Verify the requesting user owns this order
            if (!order.getUserId().equals(userId)) {
                return buildResponse(403, "Forbidden: you do not own this order");
            }

            Map<String, Object> data = orderToMap(order);
            return buildResponse(200, "OK", data);

        } catch (IllegalArgumentException e) {
            return buildResponse(404, "Order not found: " + orderId);
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Database error fetching order: " + orderId, e);
            return buildResponse(500, "Internal server error");
        }
    }

    /**
     * GET /api/orders?userId={userId} - Lists orders for the authenticated user.
     */
    public Map<String, Object> listOrders(String authHeader) {
        String userId = authFilter.authenticate(authHeader);
        if (userId == null) {
            return buildResponse(401, "Unauthorized: invalid or expired token");
        }

        try {
            List<Order> orders = orderService.getUserOrders(userId);
            List<Map<String, Object>> orderList = orders.stream()
                    .map(this::orderToMap)
                    .toList();

            Map<String, Object> data = new HashMap<>();
            data.put("orders", orderList);
            data.put("count", orderList.size());
            return buildResponse(200, "OK", data);

        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Database error listing orders for user: " + userId, e);
            return buildResponse(500, "Internal server error");
        }
    }

    /**
     * POST /api/orders/{orderId}/cancel - Cancels an order.
     */
    public Map<String, Object> cancelOrder(String authHeader, String orderId) {
        String userId = authFilter.authenticate(authHeader);
        if (userId == null) {
            return buildResponse(401, "Unauthorized: invalid or expired token");
        }

        try {
            Order order = orderService.getOrder(orderId);
            if (!order.getUserId().equals(userId)) {
                return buildResponse(403, "Forbidden: you do not own this order");
            }

            orderService.cancelOrder(orderId);

            Map<String, Object> data = new HashMap<>();
            data.put("orderId", orderId);
            data.put("status", "CANCELLED");
            return buildResponse(200, "Order cancelled", data);

        } catch (IllegalArgumentException e) {
            return buildResponse(404, e.getMessage());
        } catch (IllegalStateException e) {
            return buildResponse(409, e.getMessage());
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Database error cancelling order: " + orderId, e);
            return buildResponse(500, "Internal server error");
        }
    }

    private OrderItem mapToOrderItem(Map<String, Object> map) {
        String productId = (String) map.get("productId");
        String productName = (String) map.get("productName");
        BigDecimal unitPrice = new BigDecimal(map.get("unitPrice").toString());
        int quantity = ((Number) map.get("quantity")).intValue();
        return new OrderItem(productId, productName, unitPrice, quantity);
    }

    private Map<String, Object> orderToMap(Order order) {
        Map<String, Object> map = new HashMap<>();
        map.put("orderId", order.getOrderId());
        map.put("userId", order.getUserId());
        map.put("status", order.getStatus().name());
        map.put("totalAmount", order.getTotalAmount() != null ?
                order.getTotalAmount().toPlainString() : "0");
        map.put("createdAt", order.getCreatedAt().toString());
        map.put("itemCount", order.getItems().size());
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
