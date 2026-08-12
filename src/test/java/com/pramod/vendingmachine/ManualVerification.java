package com.pramod.vendingmachine;

import com.pramod.vendingmachine.exception.*;
import com.pramod.vendingmachine.model.*;
import com.pramod.vendingmachine.service.VendingMachine;
import com.pramod.vendingmachine.strategy.*;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class ManualVerification {

    static int passed = 0;
    static int failed = 0;

    public static void main(String[] args) throws Exception {
        shouldStartIdle();
        insertMoneyShouldTransitionIdleToHasMoney();
        shouldRejectSelectProductWhileIdle();
        shouldRejectCancelWhileIdle();
        shouldDispenseProductAndCorrectChange();
        shouldDispenseWithNoChangeWhenExactAmountInserted();
        shouldStayInHasMoneyAndAllowToppingUpWhenBalanceInsufficient();
        shouldThrowOutOfStockAndNeverGoNegative();
        shouldThrowNoSuchProductForUnknownCode();
        cancelShouldReturnExactInsertedCoins();
        shouldRollBackStockAndInventoryWhenChangeCannotBeMade();
        greedyStrategy_shouldFailWhenLimitedInventoryBlocksExactChange();
        optimalStrategy_shouldSucceedInSameScenarioWhereGreedyFails();
        shouldAllowExactlyOneOfManyConcurrentBuyersToGetTheLastUnit();
        restockShouldNotLoseUpdatesUnderConcurrentPurchasesAndRefills();

        System.out.println("\n" + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void check(String name, boolean condition) {
        if (condition) { passed++; System.out.println("PASS  " + name); }
        else { failed++; System.out.println("FAIL  " + name); }
    }

    static Map<Denomination, Integer> plentifulCoins() {
        Map<Denomination, Integer> coins = new EnumMap<>(Denomination.class);
        coins.put(Denomination.QUARTER, 20);
        coins.put(Denomination.DIME, 20);
        coins.put(Denomination.NICKEL, 20);
        coins.put(Denomination.ONE_DOLLAR, 20);
        return coins;
    }

    static VendingMachine freshMachine(Slot... slots) {
        return new VendingMachine(List.of(slots), plentifulCoins(), new OptimalChangeStrategy());
    }

    static void shouldStartIdle() {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 5));
        check("shouldStartIdle", machine.status() == MachineStatus.IDLE);
    }

    static void insertMoneyShouldTransitionIdleToHasMoney() {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 5));
        machine.insertMoney(Denomination.QUARTER);
        check("insertMoneyShouldTransitionIdleToHasMoney",
                machine.status() == MachineStatus.HAS_MONEY && machine.currentBalance() == 25);
    }

    static void shouldRejectSelectProductWhileIdle() {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 5));
        boolean threw = false;
        try { machine.selectProduct("A1"); } catch (InvalidStateException e) { threw = true; }
        check("shouldRejectSelectProductWhileIdle", threw);
    }

    static void shouldRejectCancelWhileIdle() {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 5));
        boolean threw = false;
        try { machine.cancel(); } catch (InvalidStateException e) { threw = true; }
        check("shouldRejectCancelWhileIdle", threw);
    }

    static void shouldDispenseProductAndCorrectChange() {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 5));
        machine.insertMoney(Denomination.ONE_DOLLAR);
        machine.insertMoney(Denomination.QUARTER);
        machine.insertMoney(Denomination.QUARTER);
        DispenseResult result = machine.selectProduct("A1");
        int changeValue = result.change().stream().mapToInt(Denomination::valueInCents).sum();
        check("shouldDispenseProductAndCorrectChange",
                result.product().name().equals("Coke") && changeValue == 25 && machine.status() == MachineStatus.IDLE);
    }

    static void shouldDispenseWithNoChangeWhenExactAmountInserted() {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 5));
        machine.insertMoney(Denomination.ONE_DOLLAR);
        machine.insertMoney(Denomination.QUARTER);
        DispenseResult result = machine.selectProduct("A1");
        check("shouldDispenseWithNoChangeWhenExactAmountInserted", result.change().isEmpty());
    }

    static void shouldStayInHasMoneyAndAllowToppingUpWhenBalanceInsufficient() {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 5));
        machine.insertMoney(Denomination.QUARTER);
        boolean threw = false;
        try { machine.selectProduct("A1"); } catch (InsufficientBalanceException e) { threw = true; }
        boolean stillHasMoney = machine.status() == MachineStatus.HAS_MONEY;
        machine.insertMoney(Denomination.ONE_DOLLAR);
        DispenseResult result = machine.selectProduct("A1");
        check("shouldStayInHasMoneyAndAllowToppingUpWhenBalanceInsufficient",
                threw && stillHasMoney && result.product().name().equals("Coke"));
    }

    static void shouldThrowOutOfStockAndNeverGoNegative() {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 1));
        machine.insertMoney(Denomination.ONE_DOLLAR);
        machine.insertMoney(Denomination.QUARTER);
        machine.selectProduct("A1");
        machine.insertMoney(Denomination.ONE_DOLLAR);
        machine.insertMoney(Denomination.QUARTER);
        boolean threw = false;
        try { machine.selectProduct("A1"); } catch (OutOfStockException e) { threw = true; }
        check("shouldThrowOutOfStockAndNeverGoNegative", threw && machine.slotQuantity("A1") == 0);
    }

    static void shouldThrowNoSuchProductForUnknownCode() {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 5));
        machine.insertMoney(Denomination.ONE_DOLLAR);
        boolean threw = false;
        try { machine.selectProduct("Z9"); } catch (NoSuchProductException e) { threw = true; }
        check("shouldThrowNoSuchProductForUnknownCode", threw);
    }

    static void cancelShouldReturnExactInsertedCoins() {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 5));
        machine.insertMoney(Denomination.QUARTER);
        machine.insertMoney(Denomination.DIME);
        machine.insertMoney(Denomination.ONE_DOLLAR);
        List<Denomination> refund = machine.cancel();
        check("cancelShouldReturnExactInsertedCoins",
                refund.equals(List.of(Denomination.QUARTER, Denomination.DIME, Denomination.ONE_DOLLAR))
                        && machine.status() == MachineStatus.IDLE && machine.currentBalance() == 0);
    }

    static void shouldRollBackStockAndInventoryWhenChangeCannotBeMade() {
        Map<Denomination, Integer> scarce = new EnumMap<>(Denomination.class);
        scarce.put(Denomination.QUARTER, 1);
        scarce.put(Denomination.DIME, 5);
        Product water = new Product("B1", "Water", 70);
        VendingMachine machine = new VendingMachine(List.of(new Slot(water, 5)), scarce, new GreedyChangeStrategy());

        machine.insertMoney(Denomination.ONE_DOLLAR);
        InsufficientChangeException exception = null;
        try {
            machine.selectProduct("B1");
        } catch (InsufficientChangeException e) {
            exception = e;
        }
        check("shouldRollBackStockAndInventoryWhenChangeCannotBeMade",
                exception != null && exception.refund().equals(List.of(Denomination.ONE_DOLLAR))
                        && machine.slotQuantity("B1") == 5 && machine.status() == MachineStatus.IDLE);
    }

    static void greedyStrategy_shouldFailWhenLimitedInventoryBlocksExactChange() {
        Map<Denomination, Integer> scarce = new EnumMap<>(Denomination.class);
        scarce.put(Denomination.QUARTER, 1);
        scarce.put(Denomination.DIME, 5);
        Optional<List<Denomination>> result = new GreedyChangeStrategy().calculateChange(30, scarce);
        check("greedyStrategy_shouldFailWhenLimitedInventoryBlocksExactChange", result.isEmpty());
    }

    static void optimalStrategy_shouldSucceedInSameScenarioWhereGreedyFails() {
        Map<Denomination, Integer> scarce = new EnumMap<>(Denomination.class);
        scarce.put(Denomination.QUARTER, 1);
        scarce.put(Denomination.DIME, 5);
        Optional<List<Denomination>> result = new OptimalChangeStrategy().calculateChange(30, scarce);
        check("optimalStrategy_shouldSucceedInSameScenarioWhereGreedyFails",
                result.isPresent() && result.get().equals(List.of(Denomination.DIME, Denomination.DIME, Denomination.DIME)));
    }

    static void shouldAllowExactlyOneOfManyConcurrentBuyersToGetTheLastUnit() throws Exception {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 1));
        int attemptCount = 10;
        ExecutorService executor = Executors.newFixedThreadPool(attemptCount);
        CountDownLatch startSignal = new CountDownLatch(1);

        try {
            List<Future<Boolean>> futures = new ArrayList<>();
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
            check("shouldAllowExactlyOneOfManyConcurrentBuyersToGetTheLastUnit", successCount == 1);
        } finally {
            executor.shutdownNow();
        }
    }

    static void restockShouldNotLoseUpdatesUnderConcurrentPurchasesAndRefills() throws Exception {
        VendingMachine machine = freshMachine(new Slot(new Product("A1", "Coke", 125), 10));
        int purchaseAttempts = 15;
        int restockCalls = 10;
        ExecutorService executor = Executors.newFixedThreadPool(20);
        CountDownLatch startSignal = new CountDownLatch(1);

        try {
            List<Future<Boolean>> purchaseFutures = new ArrayList<>();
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
            List<Future<?>> restockFutures = new ArrayList<>();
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
            check("restockShouldNotLoseUpdatesUnderConcurrentPurchasesAndRefills",
                    machine.slotQuantity("A1") == expectedFinal);
        } finally {
            executor.shutdownNow();
        }
    }
}
