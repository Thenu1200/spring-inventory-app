package com.thenu.inventory.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The application's clock: "what time is it now?" as a bean.
 *
 * Code that asks LocalDate.now(clock) instead of LocalDate.now() can be tested on a fixed day:
 * a test registers Clock.fixed(...) instead, and 「本日の受注」 means the same day on every run.
 * (テスタビリティ: the result no longer depends on the day the test happens to run.)
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemDefaultZone();
    }
}
