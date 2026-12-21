package com.thenu.inventory.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.thenu.inventory.entity.Order;
import com.thenu.inventory.entity.Product;
import com.thenu.inventory.form.OrderForm;
import com.thenu.inventory.form.OrderLineForm;
import com.thenu.inventory.repository.OrderRepository;
import com.thenu.inventory.service.Dashboard;
import com.thenu.inventory.service.DashboardService;
import com.thenu.inventory.service.OrderService;
import com.thenu.inventory.service.UrgentOrder;
import com.thenu.inventory.service.UrgentOrder.Due;
import com.thenu.inventory.support.DatabaseSnapshot;

/**
 * ダッシュボードの一覧 (出荷待ち・要発注・最近の受注), with "today" fixed to 2026-12-12.
 *
 * Like DashboardTest, nothing assumes which orders already exist: the tests add orders with
 * known dates and check where THOSE orders appear, relative to each other.
 */
@SpringBootTest
@DisplayName("ダッシュボードの一覧")
class DashboardListsTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            ZoneId zone = ZoneId.systemDefault();
            return Clock.fixed(TODAY.atTime(15, 0).atZone(zone).toInstant(), zone);
        }
    }

    @Autowired
    private DashboardService dashboardService;

    @Autowired
    private OrderService orderService;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JdbcTemplate jdbc;

    private MockMvc mockMvc;
    private DatabaseSnapshot snapshot;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
        snapshot = DatabaseSnapshot.take(jdbc);
    }

    @AfterEach
    void tearDown() {
        snapshot.restore();
    }

    // ---------- 出荷待ち ----------

    @Test
    @DisplayName("出荷待ちの並び: 納期遅れ（古い順）→ 本日 → 明日以降 → 指定なしは最後。同じ納期は受注の古い順")
    void awaitingOrder() {
        LocalDateTime placed = TODAY.minusDays(30).atTime(9, 0);
        Order noDate     = orderAt(placed, null);
        Order later      = orderAt(placed, TODAY.plusDays(5));
        Order today      = orderAt(placed, TODAY);
        Order lateNewer  = orderAt(placed.plusHours(1), TODAY.minusDays(3));   // same 希望納期, placed later
        Order lateOlder  = orderAt(placed, TODAY.minusDays(3));
        Order veryLate   = orderAt(placed, TODAY.minusDays(9));

        List<Integer> all = orderRepository.findAwaitingShipment(PageRequest.of(0, 1000)).stream()
                .map(Order::getId).toList();

        assertThat(all).containsSubsequence(veryLate.getId(), lateOlder.getId(), lateNewer.getId(),
                today.getId(), later.getId(), noDate.getId());

        // Every order WITH a date comes before every order WITHOUT one (MySQL alone sorts NULL first)
        List<Order> full = orderRepository.findAwaitingShipment(PageRequest.of(0, 1000));
        int firstWithout = full.stream().map(Order::getRequestedDeliveryDate).toList().indexOf(null);
        assertThat(full.subList(firstWithout, full.size()))
                .allSatisfy(o -> assertThat(o.getRequestedDeliveryDate()).isNull());
    }

    @Test
    @DisplayName("出荷待ちは受付だけ: 出荷済・キャンセルは出ない")
    void awaitingOnlyReceived() {
        Order shipped = orderAt(TODAY.minusDays(30).atStartOfDay(), TODAY.minusDays(20));
        orderService.ship(shipped.getId());
        Order cancelled = orderAt(TODAY.minusDays(30).atStartOfDay(), TODAY.minusDays(20));
        orderService.cancel(cancelled.getId());

        assertThat(orderRepository.findAwaitingShipment(PageRequest.of(0, 1000)))
                .extracting(Order::getId)
                .doesNotContain(shipped.getId(), cancelled.getId());
    }

    @Test
    @DisplayName("ダッシュボードには最大5件、最も急ぐ受注が先頭")
    void atMostFiveMostUrgentFirst() {
        for (int i = 0; i < 6; i++) {
            orderAt(TODAY.minusDays(60).atTime(9, i), LocalDate.of(2020, 1, 1).plusDays(i));
        }
        Dashboard d = dashboardService.load();

        assertThat(d.awaitingOrders()).hasSize(DashboardService.LIST_SIZE);
        assertThat(d.awaitingOrders().get(0).order().getRequestedDeliveryDate()).isEqualTo(LocalDate.of(2020, 1, 1));
        assertThat(d.awaitingOrders()).allSatisfy(u -> assertThat(u.isOverdue()).isTrue());
    }

    @Test
    @DisplayName("納期の表示: 3日前は「3日遅れ」、今日は本日、明日は明日、未指定は指定なし（Clockの日付で判定）")
    void dueLabels() {
        assertThat(urgent(TODAY.minusDays(3)).due()).isEqualTo(Due.OVERDUE);
        assertThat(urgent(TODAY.minusDays(3)).daysLate()).isEqualTo(3);
        assertThat(urgent(TODAY.minusDays(1)).daysLate()).isEqualTo(1);
        assertThat(urgent(TODAY).due()).isEqualTo(Due.TODAY);
        assertThat(urgent(TODAY).daysLate()).isZero();
        assertThat(urgent(TODAY.plusDays(1)).due()).isEqualTo(Due.TOMORROW);
        assertThat(urgent(TODAY.plusDays(2)).due()).isEqualTo(Due.LATER);
        assertThat(urgent(null).due()).isEqualTo(Due.NONE);
        assertThat(urgent(null).isOverdue()).isFalse();
    }

    // ---------- 要発注 ----------

    @Test
    @DisplayName("要発注の商品は在庫一覧（要発注のみ）の先頭5件と同じ")
    void reorderEqualsStockListTop() throws Exception {
        Dashboard d = dashboardService.load();

        @SuppressWarnings("unchecked")
        Page<Product> stockList = (Page<Product>) mockMvc.perform(get("/stock").param("lowOnly", "true"))
                .andReturn().getModelAndView().getModel().get("products");

        List<Integer> expected = stockList.getContent().stream()
                .limit(DashboardService.LIST_SIZE).map(Product::getId).toList();
        assertThat(d.reorderProducts()).extracting(Product::getId).containsExactlyElementsOf(expected);
        assertThat(d.reorderProducts()).hasSize((int) Math.min(DashboardService.LIST_SIZE, d.stock().needsReorder()));
        assertThat(d.reorderProducts()).allSatisfy(p -> assertThat(p.getStockLevel().needsReorder()).isTrue());
    }

    // ---------- 最近の受注 ----------

    @Test
    @DisplayName("最近の受注: 新しい順で、キャンセルも状態バッジつきで出る")
    void recentOrders() {
        Order older = orderAt(LocalDateTime.of(2030, 1, 1, 9, 0), null);
        Order newest = orderAt(LocalDateTime.of(2030, 1, 1, 10, 0), null);
        orderService.cancel(newest.getId());

        Dashboard d = dashboardService.load();

        assertThat(d.recentOrders()).hasSize(DashboardService.LIST_SIZE);
        assertThat(d.recentOrders()).extracting(Order::getId).startsWith(newest.getId(), older.getId());
    }

    // ---------- screen ----------

    @Test
    @DisplayName("画面: 納期遅れの行は赤で「N日遅れ」、受注・入荷へのリンク、すべて表示リンク")
    void screen() throws Exception {
        Order late = orderAt(TODAY.minusDays(60).atStartOfDay(), LocalDate.of(2020, 1, 1));
        Dashboard d = dashboardService.load();

        String html = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        long days = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.of(2020, 1, 1), TODAY);
        assertThat(html).contains("出荷待ち（納期の近い順）").contains("要発注の商品").contains("最近の受注")
                        .contains(String.format("%,d日遅れ", days))      // MessageFormat groups digits: 2,537日遅れ
                        .contains("href=\"/orders/" + late.getId() + "\"")
                        .contains("href=\"/orders?status=RECEIVED\"")
                        .contains("href=\"/orders\"");
        // the overdue row is red (whatever order Thymeleaf writes the attributes in)
        assertThat(html).containsPattern("<tr[^>]*(class=\"table-danger\"[^>]*data-order-id=\"" + late.getId()
                + "\"|data-order-id=\"" + late.getId() + "\"[^>]*class=\"table-danger\")");
        if (!d.reorderProducts().isEmpty()) {
            assertThat(html).contains("href=\"/stock/" + d.reorderProducts().get(0).getId() + "/receive\"");
        }
    }

    // ---------- helpers ----------

    private UrgentOrder urgent(LocalDate requested) {
        Order order = new Order();
        order.setRequestedDeliveryDate(requested);
        return new UrgentOrder(order, TODAY);
    }

    // Places a real order (ペン×1), then sets its order date and 希望納期
    private Order orderAt(LocalDateTime at, LocalDate requested) {
        OrderForm form = new OrderForm();
        form.setCustomerId(2);
        form.setLines(new ArrayList<>(List.of(new OrderLineForm(1, 1))));
        Order order = orderService.placeOrder(form);
        jdbc.update("UPDATE orders SET order_date = ?, requested_delivery_date = ? WHERE id = ?",
                at, requested, order.getId());
        return order;
    }
}
