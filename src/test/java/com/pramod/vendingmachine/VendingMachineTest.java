package com.pramod.vendingmachine;

import com.pramod.vendingmachine.exception.*;
import com.pramod.vendingmachine.model.*;
import com.pramod.vendingmachine.service.VendingMachine;
import com.pramod.vendingmachine.strategy.*;

import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

class VendingMachineTest {

    private Map<Denomination, Integer> plentifulCoins() {
        Map<Denomination, Integer> coins = new EnumMap<>(Denomination.class);
        coins.put(Denomination.QUARTER, 20);
        coins.put(Denomination.DIME, 20);
        coins.put(Denomination.NICKEL, 20);
        coins.put(Denomination.ONE_DOLLAR, 20);
        return coins;
    }

    private VendingMachine freshMachine(Slot... slots) {
        return new VendingMachine(List.of(slots), plentifulCoins(), new OptimalChangeStrategy());
    }

    @Test
    void shouldStartIdle() {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 5));
        assertEquals(MachineStatus.IDLE, machine.status());
    }

    @Test
    void insertMoneyShouldTransitionIdleToHasMoney() {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 5));
        machine.insertMoney(Denomination.QUARTER);
        assertEquals(MachineStatus.HAS_MONEY, machine.status());
        assertEquals(25, machine.currentBalance());
    }

    @Test
    void shouldRejectSelectProductWhileIdle() {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 5));
        assertThrows(InvalidStateException.class, () -> machine.selectProduct("A1"));
    }

    @Test
    void shouldRejectCancelWhileIdle() {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 5));
        assertThrows(InvalidStateException.class, machine::cancel);
    }

    @Test
    void shouldDispenseProductAndCorrectChange() {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 5));
        machine.insertMoney(Denomination.ONE_DOLLAR);
        machine.insertMoney(Denomination.QUARTER);
        machine.insertMoney(Denomination.QUARTER);

        DispenseResult result = machine.selectProduct("A1");

        assertEquals("Coke", result.product().name());
        assertEquals(25, result.change().stream().mapToInt(Denomination::valueInCents).sum());
        assertEquals(MachineStatus.IDLE, machine.status());
    }

    @Test
    void shouldDispenseWithNoChangeWhenExactAmountInserted() {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 5));
        machine.insertMoney(Denomination.ONE_DOLLAR);
        machine.insertMoney(Denomination.QUARTER);

        DispenseResult result = machine.selectProduct("A1");
        assertTrue(result.change().isEmpty());
    }

    @Test
    void shouldStayInHasMoneyAndAllowToppingUpWhenBalanceInsufficient() {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 5));
        machine.insertMoney(Denomination.QUARTER);

        assertThrows(InsufficientBalanceException.class, () -> machine.selectProduct("A1"));
        assertEquals(MachineStatus.HAS_MONEY, machine.status()); // money not lost

        machine.insertMoney(Denomination.ONE_DOLLAR);
        DispenseResult result = machine.selectProduct("A1"); // 25 + 100 = 125, exact
        assertEquals("Coke", result.product().name());
    }

    @Test
    void shouldThrowOutOfStockAndNeverGoNegative() {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 1));
        machine.insertMoney(Denomination.ONE_DOLLAR);
        machine.insertMoney(Denomination.QUARTER);
        machine.selectProduct("A1"); // consumes the only unit

        machine.insertMoney(Denomination.ONE_DOLLAR);
        machine.insertMoney(Denomination.QUARTER);
        assertThrows(OutOfStockException.class, () -> machine.selectProduct("A1"));
        assertEquals(0, machine.slotQuantity("A1"));
    }

    @Test
    void shouldThrowNoSuchProductForUnknownCode() {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 5));
        machine.insertMoney(Denomination.ONE_DOLLAR);
        assertThrows(NoSuchProductException.class, () -> machine.selectProduct("Z9"));
    }

    @Test
    void cancelShouldReturnExactInsertedCoins() {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 5));
        machine.insertMoney(Denomination.QUARTER);
        machine.insertMoney(Denomination.DIME);
        machine.insertMoney(Denomination.ONE_DOLLAR);

        List<Denomination> refund = machine.cancel();

        assertEquals(List.of(Denomination.QUARTER, Denomination.DIME, Denomination.ONE_DOLLAR), refund);
        assertEquals(MachineStatus.IDLE, machine.status());
        assertEquals(0, machine.currentBalance());
    }

    @Test
    void shouldRollBackStockAndInventoryWhenChangeCannotBeMade() {
        Map<Denomination, Integer> scarce = new EnumMap<>(Denomination.class);
        scarce.put(Denomination.QUARTER, 1);
        scarce.put(Denomination.DIME, 5);
        Product water = new Product("B1", "Water", 70);
        VendingMachine machine = new VendingMachine(
                List.of(new Slot(water, 5)), scarce, new GreedyChangeStrategy());

        machine.insertMoney(Denomination.ONE_DOLLAR); // owes 30 cents change, greedy can't make it

        InsufficientChangeException exception =
                assertThrows(InsufficientChangeException.class, () -> machine.selectProduct("B1"));

        assertEquals(List.of(Denomination.ONE_DOLLAR), exception.refund());
        assertEquals(5, machine.slotQuantity("B1")); // stock rolled back
        assertEquals(MachineStatus.IDLE, machine.status());
    }

    @Test
    void greedyStrategy_shouldFailWhenLimitedInventoryBlocksExactChange() {
        Map<Denomination, Integer> scarce = new EnumMap<>(Denomination.class);
        scarce.put(Denomination.QUARTER, 1);
        scarce.put(Denomination.DIME, 5);

        var result = new GreedyChangeStrategy().calculateChange(30, scarce);
        assertTrue(result.isEmpty());
    }

    @Test
    void optimalStrategy_shouldSucceedInSameScenarioWhereGreedyFails() {
        Map<Denomination, Integer> scarce = new EnumMap<>(Denomination.class);
        scarce.put(Denomination.QUARTER, 1);
        scarce.put(Denomination.DIME, 5);

        var result = new OptimalChangeStrategy().calculateChange(30, scarce);
        assertTrue(result.isPresent());
        assertEquals(List.of(Denomination.DIME, Denomination.DIME, Denomination.DIME), result.get());
    }

    @Test
    void shouldAllowExactlyOneOfManyConcurrentBuyersToGetTheLastUnit() throws Exception {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 1));
        int attemptCount = 10;
        ExecutorService executor = Executors.newFixedThreadPool(attemptCount);
        CountDownLatch startSignal = new CountDownLatch(1);

        try {
            List<Future<Boolean>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < attemptCount; i++) {
                futures.add(executor.submit(() -> {
                    startSignal.await();
                    try {
                        machine.purchase(List.of(Denomination.ONE_DOLLAR, Denomination.QUARTER), "A1");
                        return true;
                    } catch (OutOfStockException e) {
                        return false;
                    }
                }));
            }
            startSignal.countDown();

            long successCount = 0;
            for (Future<Boolean> f : futures) {
                if (f.get()) successCount++;
            }
            assertEquals(1, successCount);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void restockShouldNotLoseUpdatesUnderConcurrentPurchasesAndRefills() throws Exception {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 10));
        int purchaseAttempts = 15;
        int restockCalls = 10;
        ExecutorService executor = Executors.newFixedThreadPool(20);
        CountDownLatch startSignal = new CountDownLatch(1);

        try {
            List<Future<Boolean>> purchaseFutures = new java.util.ArrayList<>();
            for (int i = 0; i < purchaseAttempts; i++) {
                purchaseFutures.add(executor.submit(() -> {
                    startSignal.await();
                    try {
                        machine.purchase(List.of(Denomination.ONE_DOLLAR, Denomination.QUARTER), "A1");
                        return true;
                    } catch (OutOfStockException e) {
                        return false;
                    }
                }));
            }
            List<Future<?>> restockFutures = new java.util.ArrayList<>();
            for (int i = 0; i < restockCalls; i++) {
                restockFutures.add(executor.submit(() -> {
                    try {
                        startSignal.await();
                        machine.restockProduct("A1", 1);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                }));
            }

            startSignal.countDown();

            long successfulPurchases = 0;
            for (Future<Boolean> f : purchaseFutures) {
                if (f.get()) successfulPurchases++;
            }
            for (Future<?> f : restockFutures) {
                f.get();
            }

            int expectedFinal = 10 - (int) successfulPurchases + restockCalls;
            assertEquals(expectedFinal, machine.slotQuantity("A1"));
        } finally {
            executor.shutdownNow();
        }
    }
}
