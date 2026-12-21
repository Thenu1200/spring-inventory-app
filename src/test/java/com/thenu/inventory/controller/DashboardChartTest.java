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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.thenu.inventory.entity.Order;
import com.thenu.inventory.form.OrderForm;
import com.thenu.inventory.form.OrderLineForm;
import com.thenu.inventory.service.DailySales;
import com.thenu.inventory.service.Dashboard;
import com.thenu.inventory.service.DashboardService;
import com.thenu.inventory.service.OrderService;
import com.thenu.inventory.service.SalesChart;
import com.thenu.inventory.support.DatabaseSnapshot;

/**
 * 受注金額の推移 (the 14-day chart), with "today" fixed to 2026-12-12 (土).
 * The chart covers 2026-11-29 (日) to 2026-12-12 (土).
 * Each test order is ボールペン（黒）×10 = ¥1,200 税抜.
 */
@SpringBootTest
@DisplayName("ダッシュボードの受注金額グラフ")
class DashboardChartTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);
    private static final LocalDate FIRST = LocalDate.of(2026, 11, 29);
    private static final int ORDER_AMOUNT = 1200;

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

    @Test
    @DisplayName("ちょうど14日分、古い順（11/29〜12/12）。ラベルは曜日つき、土日の印つき")
    void fourteenDaysInOrder() {
        SalesChart chart = dashboardService.load().salesChart();

        assertThat(chart.days()).hasSize(DashboardService.CHART_DAYS);
        assertThat(chart.days()).extracting(DailySales::day)
                .containsExactlyElementsOf(FIRST.datesUntil(TODAY.plusDays(1)).toList());
        assertThat(chart.labels()).startsWith("11/29(日)", "11/30(月)").endsWith("12/12(土)");
        assertThat(chart.weekends()).startsWith(true, false).endsWith(true);
    }

    @Test
    @DisplayName("各日の金額はSQLで直接集計した値と一致し、受注のない日は0（キャンセル除く）")
    void everyDayMatchesTheDatabase() {
        SalesChart chart = dashboardService.load().salesChart();

        for (DailySales day : chart.days()) {
            Long expected = jdbc.queryForObject("""
                    SELECT COALESCE(SUM(subtotal), 0) FROM orders
                    WHERE status <> 'CANCELLED' AND DATE(order_date) = ?
                    """, Long.class, day.day());
            assertThat(day.amount()).as(day.day().toString()).isEqualTo(expected);
        }
        // the seed data has days without orders in this period: they are there, as 0
        assertThat(chart.amounts()).contains(0L);
    }

    @Test
    @DisplayName("境界: 11/29 00:00 と 12/12 23:59:59 は入り、11/28 23:59:59 と 12/13 00:00 は入らない")
    void boundaries() {
        SalesChart before = dashboardService.load().salesChart();

        orderAt(FIRST.atStartOfDay());
        orderAt(TODAY.atTime(23, 59, 59));
        orderAt(FIRST.minusDays(1).atTime(23, 59, 59));
        orderAt(TODAY.plusDays(1).atStartOfDay());

        SalesChart after = dashboardService.load().salesChart();
        assertThat(after.amounts().get(0) - before.amounts().get(0)).isEqualTo(ORDER_AMOUNT);
        assertThat(after.amounts().get(13) - before.amounts().get(13)).isEqualTo(ORDER_AMOUNT);
        assertThat(after.total() - before.total()).isEqualTo(2 * ORDER_AMOUNT);
        assertThat(after.orderCount() - before.orderCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("キャンセルは含まない。今日の棒は「本日の受注」カードと同じ金額")
    void cancelledExcludedAndTodayMatchesTheCard() {
        SalesChart before = dashboardService.load().salesChart();
        orderAt(TODAY.atTime(10, 0));
        Order cancelled = orderAt(TODAY.atTime(11, 0));
        orderService.cancel(cancelled.getId());

        Dashboard d = dashboardService.load();
        SalesChart after = d.salesChart();
        assertThat(after.amounts().get(13) - before.amounts().get(13)).isEqualTo(ORDER_AMOUNT);
        assertThat(after.days().get(13).amount()).isEqualTo(d.todayOrders().amount());
        assertThat(after.days().get(13).count()).isEqualTo(d.todayOrders().count());
    }

    @Test
    @DisplayName("合計・1日平均（受注のない日も0として数え、四捨五入）")
    void totalAndAverage() {
        LocalDate day = LocalDate.of(2026, 12, 1);
        SalesChart chart = new SalesChart(List.of(
                new DailySales(day, 1, 50), DailySales.none(day.plusDays(1)),
                DailySales.none(day.plusDays(2)), DailySales.none(day.plusDays(3))));

        assertThat(chart.total()).isEqualTo(50);
        assertThat(chart.average()).isEqualTo(13);          // 12.5 → 13
        assertThat(chart.orderCount()).isEqualTo(1);
        assertThat(new SalesChart(List.of()).average()).isZero();
    }

    @Test
    @DisplayName("画面: グラフのデータをJSONで埋め込み、Chart.jsはSRIつきで読み込む")
    void screen() throws Exception {
        SalesChart chart = dashboardService.load().salesChart();

        String html = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(html).contains("受注金額の推移（直近14日・税抜）")
                        .contains("window.salesChartData")
                        // inlined as escaped JSON: "/" → "\/" and 日 → \u65E5 (nothing can break out of the script)
                        .contains("[\"11\\/29(\\u65E5)\",\"11\\/30(\\u6708)\"")
                        .contains(chart.amounts().toString().replace(" ", ""))
                        .contains("chart.umd.min.js\"")
                        .contains("integrity=\"sha384-")
                        .contains("/js/dashboard-chart.js")
                        .contains("id=\"sales-chart\"")
                        .contains("14日間合計 ¥" + String.format("%,d", chart.total()));
    }

    // Places a real order (ペン×10 = ¥1,200), then moves its order date to `at`
    private Order orderAt(LocalDateTime at) {
        OrderForm form = new OrderForm();
        form.setCustomerId(2);
        form.setLines(new ArrayList<>(List.of(new OrderLineForm(1, 10))));
        Order order = orderService.placeOrder(form);
        jdbc.update("UPDATE orders SET order_date = ? WHERE id = ?", at, order.getId());
        return order;
    }
}
