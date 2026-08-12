package com.pramod.vendingmachine.model;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Independently thread-safe via {@link AtomicInteger}, deliberately -
 * not because customer transactions need it (those are already fully
 * serialized by {@code VendingMachine}'s own coarse lock), but because
 * restocking is designed to bypass that lock entirely (see
 * {@code VendingMachine.restockProduct}), so this needs to stay correct
 * under genuinely concurrent access from both a transaction and a
 * restock happening at the same time.
 */
public final class Slot {

    private final Product product;
    private final AtomicInteger quantity;

    public Slot(Product product, int initialQuantity) {
        this.product = product;
        this.quantity = new AtomicInteger(initialQuantity);
    }

    public Product product() {
        return product;
    }

    public int quantity() {
        return quantity.get();
    }

    public boolean tryDecrement() {
        while (true) {
            int current = quantity.get();
            if (current <= 0) {
                return false;
            }
            if (quantity.compareAndSet(current, current - 1)) {
                return true;
            }
        }
    }

    public void increment(int amount) {
        quantity.addAndGet(amount);
    }
}
