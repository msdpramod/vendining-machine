package com.pramod.vendingmachine.service;

import com.pramod.vendingmachine.exception.NoSuchProductException;
import com.pramod.vendingmachine.model.*;
import com.pramod.vendingmachine.state.IdleState;
import com.pramod.vendingmachine.state.VendingMachineState;
import com.pramod.vendingmachine.strategy.ChangeCalculationStrategy;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The GoF State pattern's Context: holds the current
 * {@link VendingMachineState} and delegates every customer-facing
 * action to it. Also the public-facing aggregate root - a deliberate,
 * common simplification of not introducing a separate wrapper class
 * purely to keep those two roles apart.
 *
 * <p>Two intentionally different locking tiers coexist here:
 * {@code insertMoney}/{@code selectProduct}/{@code cancel} are
 * {@code synchronized} on the whole machine - a single coarse lock,
 * and correctly so: a physical vending machine only ever serves one
 * transaction at a time, so full serialization here isn't a shortcut,
 * it's the semantically right match for the domain (contrast this
 * with e.g. the sibling Meeting Scheduler's per-resource locks, which
 * were fine-grained specifically because unrelated bookings SHOULD
 * proceed concurrently). Restocking and coin refills, by contrast,
 * deliberately do NOT take that lock - a technician topping up a slot
 * shouldn't have to wait for an unrelated customer transaction to
 * finish - and rely instead on {@link Slot}'s own independent
 * thread-safety.
 */
public final class VendingMachine {

    private final Map<String, Slot> slotsByCode = new ConcurrentHashMap<>();
    private final Map<Denomination, Integer> coinInventory = new ConcurrentHashMap<>();
    private final ChangeCalculationStrategy changeStrategy;
    private final List<Denomination> insertedCoins = new CopyOnWriteArrayList<>();

    private volatile VendingMachineState state = IdleState.INSTANCE;

    public VendingMachine(List<Slot> slots, Map<Denomination, Integer> initialCoinInventory,
                           ChangeCalculationStrategy changeStrategy) {
        for (Slot slot : slots) {
            slotsByCode.put(slot.product().code(), slot);
        }
        coinInventory.putAll(initialCoinInventory);
        this.changeStrategy = changeStrategy;
    }

    public synchronized void insertMoney(Denomination denomination) {
        state.insertMoney(this, denomination);
    }

    public synchronized DispenseResult selectProduct(String productCode) {
        return state.selectProduct(this, productCode);
    }

    /**
     * Convenience for a caller's whole interaction (insert every coin,
     * then select a product) as one atomic unit. This matters: each of
     * {@code insertMoney}/{@code selectProduct} is individually
     * synchronized, but that alone does NOT make a multi-call sequence
     * atomic - another thread's calls could interleave between two of
     * "the same session's" calls, since the inserted-coins balance is
     * shared machine state with no session boundary of its own. Java's
     * {@code synchronized} is reentrant, so this method holding the
     * monitor for the whole sequence (including the calls it makes back
     * into the other synchronized methods) is what actually closes that
     * gap - discovered by a concurrency test that intermittently failed
     * with a spurious InsufficientBalanceException before this existed.
     */
    public synchronized DispenseResult purchase(List<Denomination> coins, String productCode) {
        for (Denomination coin : coins) {
            insertMoney(coin);
        }
        return selectProduct(productCode);
    }

    public synchronized List<Denomination> cancel() {
        return state.cancel(this);
    }

    public synchronized MachineStatus status() {
        return state.status();
    }

    public synchronized int currentBalance() {
        return insertedCoins.stream().mapToInt(Denomination::valueInCents).sum();
    }

    /** Bypasses the transaction lock on purpose - see class docs. */
    public void restockProduct(String productCode, int quantity) {
        requireSlot(productCode).increment(quantity);
    }

    /** Bypasses the transaction lock on purpose - see class docs. */
    public void refillCoins(Denomination denomination, int count) {
        coinInventory.merge(denomination, count, Integer::sum);
    }

    public int slotQuantity(String productCode) {
        return requireSlot(productCode).quantity();
    }

    public int coinCount(Denomination denomination) {
        return coinInventory.getOrDefault(denomination, 0);
    }

    // ---- Methods below are for VendingMachineState implementations, not typically called directly. ----

    public void appendInsertedCoin(Denomination denomination) {
        insertedCoins.add(denomination);
    }

    public List<Denomination> drainInsertedCoins() {
        List<Denomination> copy = List.copyOf(insertedCoins);
        insertedCoins.clear();
        return copy;
    }

    public void setState(VendingMachineState newState) {
        this.state = newState;
    }

    public Slot requireSlot(String productCode) {
        Slot slot = slotsByCode.get(productCode);
        if (slot == null) {
            throw new NoSuchProductException("No product found for code " + productCode);
        }
        return slot;
    }

    public Map<Denomination, Integer> coinInventorySnapshot() {
        return Map.copyOf(coinInventory);
    }

    public void addCoinsToInventory(List<Denomination> coins) {
        for (Denomination coin : coins) {
            coinInventory.merge(coin, 1, Integer::sum);
        }
    }

    public void removeCoinsFromInventory(List<Denomination> coins) {
        for (Denomination coin : coins) {
            coinInventory.merge(coin, -1, Integer::sum);
        }
    }

    public ChangeCalculationStrategy changeStrategy() {
        return changeStrategy;
    }
}
