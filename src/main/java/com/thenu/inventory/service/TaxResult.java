package com.thenu.inventory.service;

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

/**
 * The result of a tax calculation for one order.
 *
 * subtotalByRate and taxByRate are keyed by tax rate (8, 10) and sorted, so screens
 * can show 「8%対象」 before 「10%対象」, as an invoice (適格請求書) must list them.
 *
 * A record is a class that only holds data: Java generates the constructor,
 * the getters (subtotal(), taxAmount(), ...), equals, hashCode and toString.
 */
public record TaxResult(
        int subtotal,
        int taxAmount,
        Map<Integer, Integer> subtotalByRate,
        Map<Integer, Integer> taxByRate) {

    // Compact constructor: runs before the fields are set.
    // Copies the maps so nobody can change them afterwards (the copy keeps the sort order).
    public TaxResult {
        subtotalByRate = Collections.unmodifiableMap(new TreeMap<>(subtotalByRate));
        taxByRate = Collections.unmodifiableMap(new TreeMap<>(taxByRate));
    }

    public int total() {
        return subtotal + taxAmount;
    }
}
