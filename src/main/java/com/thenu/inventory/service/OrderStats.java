package com.thenu.inventory.service;

/**
 * Number of orders and their 受注金額（税抜, the subtotal) in a period, cancelled orders excluded.
 * Built directly by the JPQL query OrderRepository.statsBetween() ("SELECT new ...").
 */
public record OrderStats(long count, long amount) {
}
