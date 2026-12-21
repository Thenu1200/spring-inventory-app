package com.thenu.inventory.exception;

/**
 * 棚卸調整: the stock changed after the screen showed it (e.g. an order or a receipt came in
 * while someone was counting). The count can't be trusted against the new number, so the
 * adjustment is refused and the user has to look again.
 *
 * This is an OPTIMISTIC check (楽観的チェック) on top of the pessimistic row lock:
 * the lock stops two saves from overlapping; this stops a save based on an old screen.
 */
public class StockChangedException extends RuntimeException {

    private final int expected;
    private final int actual;

    public StockChangedException(String sku, int expected, int actual) {
        super("Stock of " + sku + " changed: shown " + expected + ", now " + actual);
        this.expected = expected;
        this.actual = actual;
    }

    public int getExpected() {
        return expected;
    }

    public int getActual() {
        return actual;
    }
}
