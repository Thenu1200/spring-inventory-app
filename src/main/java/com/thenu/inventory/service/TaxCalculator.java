package com.thenu.inventory.service;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.thenu.inventory.entity.OrderItem;

/**
 * 消費税計算 (consumption tax calculation).
 *
 * Rule (matches the インボイス制度 / qualified invoice system):
 *   1. add up the line totals separately for each tax rate
 *   2. calculate the tax once per rate, on that rate's total
 *   3. round down (切り捨て) to whole yen
 * Rounding per line instead would give a different (and non-compliant) result.
 *
 * Pure calculation: no database, no state, so it is easy to unit test.
 */
@Component
public class TaxCalculator {

    public TaxResult calculate(List<OrderItem> items) {
        // 1. line totals grouped by tax rate, e.g. {8=2340, 10=7900}.
        //    TreeMap keeps the rates sorted; summingLong avoids silent int overflow.
        Map<Integer, Long> totalsByRate = items.stream()
                .collect(Collectors.groupingBy(
                        OrderItem::getTaxRate,
                        TreeMap::new,
                        Collectors.summingLong(OrderItem::getLineTotal)));

        // 2. tax per rate, rounded down
        Map<Integer, Integer> subtotalByRate = new TreeMap<>();
        Map<Integer, Integer> taxByRate = new TreeMap<>();
        long subtotal = 0;
        long taxAmount = 0;
        for (Map.Entry<Integer, Long> entry : totalsByRate.entrySet()) {
            int rate = entry.getKey();
            long rateSubtotal = entry.getValue();
            long rateTax = taxFor(rateSubtotal, rate);

            subtotalByRate.put(rate, Math.toIntExact(rateSubtotal));
            taxByRate.put(rate, Math.toIntExact(rateTax));
            subtotal += rateSubtotal;
            taxAmount += rateTax;
        }

        // 3. totals. toIntExact throws instead of silently wrapping around if an amount
        //    is too big for an INT column (about ¥2.1 billion)
        return new TaxResult(Math.toIntExact(subtotal), Math.toIntExact(taxAmount),
                subtotalByRate, taxByRate);
    }

    // Whole numbers only: no double, so no floating-point error (0.08 can't be stored exactly).
    // For positive numbers, integer division rounds down, which is exactly 切り捨て.
    // long, because amount * rate overflows int above about ¥214 million.
    static long taxFor(long amount, int rate) {
        return amount * rate / 100;
    }
}
