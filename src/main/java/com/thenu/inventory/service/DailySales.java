package com.thenu.inventory.service;

import java.time.LocalDate;

/**
 * One day of 受注: number of orders and 受注金額（税抜）, cancelled orders excluded.
 * Built by OrderRepository.dailySales() ("SELECT new ..."), or by none() for a day without orders.
 */
public record DailySales(LocalDate day, long count, long amount) {

    public static DailySales none(LocalDate day) {
        return new DailySales(day, 0, 0);
    }
}
