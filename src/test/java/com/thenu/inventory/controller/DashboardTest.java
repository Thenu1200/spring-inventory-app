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

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.thenu.inventory.entity.Order;
import com.thenu.inventory.form.OrderForm;
import com.thenu.inventory.form.OrderLineForm;
import com.thenu.inventory.service.Dashboard;
import com.thenu.inventory.service.DashboardService;
import com.thenu.inventory.service.OrderService;
import com.thenu.inventory.service.StockService;
import com.thenu.inventory.support.DatabaseSnapshot;

import jakarta.persistence.EntityManagerFactory;

/**
 * ダッシュボード with a FIXED clock: "today" is always 2026-12-12 (a Saturday) in this test,
 * whatever day it really is.
 *
 * The test doesn't assume what orders already exist (you keep placing orders in the app):
 * it reads the dashboard, adds orders at exact times, and checks how much each figure CHANGED.
 * Each test order is ボールペン（黒）×10 = ¥1,200 税抜.
 */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@DisplayName("ダッシュボード")
class DashboardTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);
    private static final int ORDER_AMOUNT = 1200;

    // A nested @TestConfiguration is picked up automatically by @SpringBootTest.
    // @Primary: this Clock wins over the application's ClockConfig.clock() in this test.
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
    private StockService stockService;

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private MockMvc mockMvc;
    private DatabaseSnapshot snapshot;
    private Dashboard before;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
        snapshot = DatabaseSnapshot.take(jdbc);
        before = dashboardService.load();
    }

    @AfterEach
    void tearDown() {
        snapshot.restore();
    }

    @Test
    @DisplayName("「今日」は固定したClockの日付")
    void todayComesFromTheClock() {
        assertThat(before.today()).isEqualTo(TODAY);
    }

    @Test
    @DisplayName("本日の受注: 00:00:00 と 23:59:59 は今日、前日23:59:59と翌日00:00:00は今日ではない（今月には入る）")
    void todayBoundaries() {
        orderAt(TODAY.atStartOfDay());                      // today
        orderAt(TODAY.atTime(23, 59, 59));                  // today
        orderAt(TODAY.minusDays(1).atTime(23, 59, 59));     // yesterday
        orderAt(TODAY.plusDays(1).atStartOfDay());          // tomorrow

        Dashboard after = dashboardService.load();
        assertThat(after.todayOrders().count() - before.todayOrders().count()).isEqualTo(2);
        assertThat(after.todayOrders().amount() - before.todayOrders().amount()).isEqualTo(2 * ORDER_AMOUNT);
        assertThat(after.monthOrders().count() - before.monthOrders().count()).isEqualTo(4);
    }

    @Test
    @DisplayName("今月の受注: 12/1 00:00 と 12/31 23:59:59 は今月、11/30 と 1/1 は含まない")
    void monthBoundaries() {
        orderAt(LocalDateTime.of(2026, 11, 30, 23, 59, 59));
        orderAt(LocalDateTime.of(2026, 12, 1, 0, 0, 0));
        orderAt(LocalDateTime.of(2026, 12, 31, 23, 59, 59));
        orderAt(LocalDateTime.of(2027, 1, 1, 0, 0, 0));

        Dashboard after = dashboardService.load();
        assertThat(after.monthOrders().count() - before.monthOrders().count()).isEqualTo(2);
        assertThat(after.monthOrders().amount() - before.monthOrders().amount()).isEqualTo(2 * ORDER_AMOUNT);
    }

    @Test
    @DisplayName("キャンセルした受注は、本日・今月の受注にも出荷待ちにも数えない")
    void cancelledOrdersAreNotCounted() {
        Order order = orderAt(TODAY.atTime(10, 0));
        orderService.cancel(order.getId());

        Dashboard after = dashboardService.load();
        assertThat(after.todayOrders()).isEqualTo(before.todayOrders());
        assertThat(after.monthOrders()).isEqualTo(before.monthOrders());
        assertThat(after.awaitingShipment()).isEqualTo(before.awaitingShipment());
    }

    @Test
    @DisplayName("出荷待ちと納期遅れ: 希望納期が昨日の受付だけが納期遅れ（今日・未指定・出荷済は違う）")
    void awaitingShipmentAndOverdue() {
        withRequestedDate(orderAt(TODAY.minusDays(5).atTime(9, 0)), TODAY.minusDays(1));   // 受付, overdue
        withRequestedDate(orderAt(TODAY.minusDays(5).atTime(9, 0)), TODAY);                // 受付, due today: not yet
        orderAt(TODAY.minusDays(5).atTime(9, 0));                                          // 受付, no date
        Order shipped = withRequestedDate(orderAt(TODAY.minusDays(20).atTime(9, 0)), TODAY.minusDays(10));
        orderService.ship(shipped.getId());                                                // 出荷済: neither

        Dashboard after = dashboardService.load();
        assertThat(after.awaitingShipment() - before.awaitingShipment()).isEqualTo(3);
        assertThat(after.overdue() - before.overdue()).isEqualTo(1);
    }

    @Test
    @DisplayName("在庫アラートは在庫一覧と同じ件数")
    void stockCardMatchesStockList() {
        assertThat(before.stock()).isEqualTo(stockService.summary());
    }

    @Test
    @DisplayName("画面: 日付・金額・件数を表示し、各カードは絞り込んだ一覧へリンクする")
    void screen() throws Exception {
        orderAt(TODAY.atTime(9, 30));
        Dashboard d = dashboardService.load();

        String html = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(html).contains("2026年12月12日（土）")
                        .contains("id=\"kpi-today-count\">" + d.todayOrders().count() + "件<")
                        .contains("¥" + String.format("%,d", d.monthOrders().amount()))
                        .contains("id=\"kpi-awaiting\">" + d.awaitingShipment() + "件<")
                        // links behind each card
                        .contains("href=\"/orders?dateFrom=2026-12-12&amp;dateTo=2026-12-12\"")
                        .contains("href=\"/orders?dateFrom=2026-12-01&amp;dateTo=2026-12-31\"")
                        .contains("href=\"/orders?status=RECEIVED\"")
                        .contains("href=\"/stock?lowOnly=true\"");
        if (d.overdue() > 0) {
            assertThat(html).contains("うち納期遅れ " + d.overdue() + "件");
        }
    }

    @Test
    @DisplayName("SQLは件数に関係なく最大10回（カード5 + 一覧3 + 要発注の件数1 + グラフ1）。一覧の顧客名はJOIN FETCH（N+1なし）")
    void fixedNumberOfStatements() throws Exception {
        for (int i = 0; i < 5; i++) {
            orderAt(TODAY.atTime(8, i));
        }
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        mockMvc.perform(get("/")).andExpect(status().isOk());

        assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(10);
    }

    // ---------- helpers ----------

    // Places a real order (stock, movements and all), then moves its order date to `at`
    private Order orderAt(LocalDateTime at) {
        OrderForm form = new OrderForm();
        form.setCustomerId(2);
        form.setLines(new ArrayList<>(List.of(new OrderLineForm(1, 10))));     // ペン×10 = ¥1,200
        Order order = orderService.placeOrder(form);
        jdbc.update("UPDATE orders SET order_date = ? WHERE id = ?", at, order.getId());
        return order;
    }

    private Order withRequestedDate(Order order, LocalDate requested) {
        jdbc.update("UPDATE orders SET requested_delivery_date = ? WHERE id = ?", requested, order.getId());
        return order;
    }
}
