package com.thenu.inventory.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.thenu.inventory.entity.enums.OrderStatus;
import com.thenu.inventory.exception.IllegalOrderStatusException;

/**
 * 状態遷移 (status transitions) of an order. A plain unit test: no Spring, no database,
 * so it runs in milliseconds.
 */
@DisplayName("Order 状態遷移")
class OrderStatusTransitionTest {

    @Test
    @DisplayName("許可される遷移は 受付→出荷済 と 受付→キャンセル の2つだけ")
    void onlyTwoTransitionsAreAllowed() {
        List<String> allowed = new ArrayList<>();
        for (OrderStatus from : OrderStatus.values()) {
            for (OrderStatus to : OrderStatus.values()) {
                if (from.canMoveTo(to)) {
                    allowed.add(from + "->" + to);
                }
            }
        }
        assertThat(allowed).containsExactlyInAnyOrder("RECEIVED->SHIPPED", "RECEIVED->CANCELLED");
    }

    @Test
    @DisplayName("受付の受注は出荷できる")
    void receivedOrder_canBeShipped() {
        Order order = newOrder();
        assertThat(order.isShippable()).isTrue();

        order.ship();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.SHIPPED);
        assertThat(order.isShippable()).isFalse();
        assertThat(order.isCancellable()).isFalse();
    }

    @Test
    @DisplayName("受付の受注はキャンセルできる")
    void receivedOrder_canBeCancelled() {
        Order order = newOrder();
        assertThat(order.isCancellable()).isTrue();

        order.cancel();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.isShippable()).isFalse();
        assertThat(order.isCancellable()).isFalse();
    }

    @Test
    @DisplayName("出荷済の受注は、出荷もキャンセルもできない（状態は変わらない）")
    void shippedOrder_isFinal() {
        Order order = newOrder();
        order.ship();

        assertThatThrownBy(order::ship).isInstanceOf(IllegalOrderStatusException.class);
        assertThatThrownBy(order::cancel)
                .isInstanceOfSatisfying(IllegalOrderStatusException.class, e -> {
                    assertThat(e.getOrderNumber()).isEqualTo("ORD-TEST-0001");
                    assertThat(e.getCurrentStatus()).isEqualTo(OrderStatus.SHIPPED);
                    assertThat(e.getRequestedStatus()).isEqualTo(OrderStatus.CANCELLED);
                });
        assertThat(order.getStatus()).isEqualTo(OrderStatus.SHIPPED);
    }

    @Test
    @DisplayName("キャンセル済の受注は、出荷もキャンセルもできない（二重キャンセル防止）")
    void cancelledOrder_isFinal() {
        Order order = newOrder();
        order.cancel();

        assertThatThrownBy(order::cancel).isInstanceOf(IllegalOrderStatusException.class);
        assertThatThrownBy(order::ship).isInstanceOf(IllegalOrderStatusException.class);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
    }

    private static Order newOrder() {
        Order order = new Order();             // a new order starts as RECEIVED
        order.setOrderNumber("ORD-TEST-0001");
        return order;
    }
}
