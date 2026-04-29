package com.example.service;

import com.example.dao.OrderDao;
import com.example.dao.PaymentDao;
import com.example.model.Order;
import com.example.model.Order.OrderItem;
import com.example.model.Payment;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;

/**
 * Unit tests for OrderService.
 * Uses simple assertion pattern without external test framework dependency.
 */
public class OrderServiceTest {

    private OrderDao orderDao;
    private PaymentDao paymentDao;
    private UserService userService;
    private OrderService orderService;

    /**
     * Sets up test fixtures.
     */
    public void setUp() {
        orderDao = new OrderDao();
        paymentDao = new PaymentDao();
        userService = new UserService(new com.example.dao.UserDao());
        orderService = new OrderService(orderDao, paymentDao, userService);
    }

    /**
     * Tests that createOrder rejects null userId.
     */
    public void testCreateOrderWithNullUserId() {
        try {
            List<OrderItem> items = Arrays.asList(
                    new OrderItem("P001", "Widget", new BigDecimal("10.00"), 1)
            );
            orderService.createOrder(null, items);
            fail("Expected IllegalArgumentException for null userId");
        } catch (IllegalArgumentException e) {
            assertEquals("User ID must not be null or empty", e.getMessage());
        } catch (SQLException e) {
            fail("Unexpected SQLException: " + e.getMessage());
        }
    }

    /**
     * Tests that createOrder rejects empty items list.
     */
    public void testCreateOrderWithEmptyItems() {
        try {
            orderService.createOrder("USR-123", List.of());
            fail("Expected IllegalArgumentException for empty items");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("at least one item"));
        } catch (SQLException e) {
            fail("Unexpected SQLException: " + e.getMessage());
        }
    }

    /**
     * Tests that createOrder rejects negative unit price.
     */
    public void testCreateOrderWithNegativePrice() {
        try {
            List<OrderItem> items = Arrays.asList(
                    new OrderItem("P001", "Widget", new BigDecimal("-5.00"), 1)
            );
            orderService.createOrder("USR-123", items);
            fail("Expected IllegalArgumentException for negative price");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("positive"));
        } catch (SQLException e) {
            fail("Unexpected SQLException: " + e.getMessage());
        }
    }

    /**
     * Tests that getOrder rejects null orderId.
     */
    public void testGetOrderWithNullId() {
        try {
            orderService.getOrder(null);
            fail("Expected IllegalArgumentException for null orderId");
        } catch (IllegalArgumentException e) {
            assertEquals("Order ID must not be null or empty", e.getMessage());
        } catch (SQLException e) {
            fail("Unexpected SQLException: " + e.getMessage());
        }
    }

    /**
     * Tests that cancelOrder rejects already-shipped orders.
     */
    public void testCancelShippedOrder() {
        // This test would require a mock DAO to set up a shipped order
        // Placeholder for integration test
    }

    /**
     * Tests BigDecimal total calculation.
     */
    public void testOrderTotalCalculation() {
        Order order = new Order("ORD-TEST123456", "USR-001");
        order.addItem(new OrderItem("P001", "Widget A", new BigDecimal("10.50"), 3));
        order.addItem(new OrderItem("P002", "Widget B", new BigDecimal("25.99"), 2));

        BigDecimal total = order.calculateTotal();
        BigDecimal expected = new BigDecimal("10.50").multiply(BigDecimal.valueOf(3))
                .add(new BigDecimal("25.99").multiply(BigDecimal.valueOf(2)));

        assertEquals(expected, total);
    }

    /**
     * Tests that order item list is unmodifiable.
     */
    public void testOrderItemsUnmodifiable() {
        Order order = new Order("ORD-TEST123456", "USR-001");
        order.addItem(new OrderItem("P001", "Widget", new BigDecimal("10.00"), 1));

        try {
            order.getItems().add(new OrderItem("P002", "Hack", BigDecimal.ONE, 1));
            fail("Expected UnsupportedOperationException");
        } catch (UnsupportedOperationException e) {
            // Expected
        }
    }

    /**
     * Runs all tests.
     */
    public static void main(String[] args) {
        OrderServiceTest test = new OrderServiceTest();
        test.setUp();

        System.out.println("Running OrderServiceTest...");

        try {
            test.testCreateOrderWithNullUserId();
            System.out.println("  PASS: testCreateOrderWithNullUserId");
        } catch (AssertionError e) {
            System.out.println("  FAIL: testCreateOrderWithNullUserId - " + e.getMessage());
        }

        try {
            test.testCreateOrderWithEmptyItems();
            System.out.println("  PASS: testCreateOrderWithEmptyItems");
        } catch (AssertionError e) {
            System.out.println("  FAIL: testCreateOrderWithEmptyItems - " + e.getMessage());
        }

        try {
            test.testCreateOrderWithNegativePrice();
            System.out.println("  PASS: testCreateOrderWithNegativePrice");
        } catch (AssertionError e) {
            System.out.println("  FAIL: testCreateOrderWithNegativePrice - " + e.getMessage());
        }

        try {
            test.testGetOrderWithNullId();
            System.out.println("  PASS: testGetOrderWithNullId");
        } catch (AssertionError e) {
            System.out.println("  FAIL: testGetOrderWithNullId - " + e.getMessage());
        }

        try {
            test.testOrderTotalCalculation();
            System.out.println("  PASS: testOrderTotalCalculation");
        } catch (AssertionError e) {
            System.out.println("  FAIL: testOrderTotalCalculation - " + e.getMessage());
        }

        try {
            test.testOrderItemsUnmodifiable();
            System.out.println("  PASS: testOrderItemsUnmodifiable");
        } catch (AssertionError e) {
            System.out.println("  FAIL: testOrderItemsUnmodifiable - " + e.getMessage());
        }

        System.out.println("Done.");
    }

    // Simple assertion helpers
    private static void assertEquals(Object expected, Object actual) {
        if (!expected.equals(actual)) {
            throw new AssertionError("Expected: " + expected + ", Actual: " + actual);
        }
    }

    private static void assertTrue(boolean condition) {
        if (!condition) {
            throw new AssertionError("Assertion failed: expected true");
        }
    }

    private static void fail(String message) {
        throw new AssertionError(message);
    }
}
