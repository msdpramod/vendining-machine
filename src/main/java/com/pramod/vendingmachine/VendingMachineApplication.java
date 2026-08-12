package com.pramod.vendingmachine;

import com.pramod.vendingmachine.exception.*;
import com.pramod.vendingmachine.model.*;
import com.pramod.vendingmachine.service.VendingMachine;
import com.pramod.vendingmachine.strategy.*;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Run with: java -cp out com.pramod.vendingmachine.VendingMachineApplication
 */
public final class VendingMachineApplication {

    public static void main(String[] args) {
        Product coke = new Product("A1", "Coke", 125);
        Product chips = new Product("A2", "Chips", 150);

        Map<Denomination, Integer> coins = new EnumMap<>(Denomination.class);
        coins.put(Denomination.QUARTER, 10);
        coins.put(Denomination.DIME, 10);
        coins.put(Denomination.NICKEL, 10);

        VendingMachine machine = new VendingMachine(
                List.of(new Slot(coke, 2), new Slot(chips, 1)),
                coins,
                new OptimalChangeStrategy()
        );

        System.out.println("Status: " + machine.status());

        try {
            machine.selectProduct("A1");
        } catch (InvalidStateException e) {
            System.out.println("Expected: " + e.getMessage());
        }

        machine.insertMoney(Denomination.ONE_DOLLAR);
        machine.insertMoney(Denomination.QUARTER);
        machine.insertMoney(Denomination.QUARTER);
        System.out.println("Status after inserting $1.50: " + machine.status()
                + ", balance: " + machine.currentBalance());

        DispenseResult result = machine.selectProduct("A1");
        System.out.println("Dispensed " + result.product().name() + ", change: " + result.change());
        System.out.println("Status after purchase: " + machine.status());

        // Insufficient balance - stays HasMoney, doesn't lose the money.
        machine.insertMoney(Denomination.QUARTER);
        try {
            machine.selectProduct("A2"); // Chips cost 150, only inserted 25
        } catch (InsufficientBalanceException e) {
            System.out.println("\nExpected: " + e.getMessage());
        }
        machine.insertMoney(Denomination.ONE_DOLLAR);
        machine.insertMoney(Denomination.QUARTER);
        DispenseResult chipsResult = machine.selectProduct("A2"); // now 150 exactly
        System.out.println("Now succeeded: dispensed " + chipsResult.product().name()
                + ", change: " + chipsResult.change());

        // Out of stock.
        try {
            machine.insertMoney(Denomination.ONE_DOLLAR);
            machine.insertMoney(Denomination.QUARTER);
            machine.insertMoney(Denomination.QUARTER);
            machine.selectProduct("A2"); // chips slot now empty
        } catch (OutOfStockException e) {
            System.out.println("\nExpected: " + e.getMessage() + " (refund: " + e.refund() + ")");
        }

        // Greedy vs optimal change-making under limited inventory.
        System.out.println("\n--- Greedy vs Optimal change-making ---");
        Product water = new Product("B1", "Water", 70); // 70 cents, paid with a $1 bill -> 30 cents change owed
        Map<Denomination, Integer> scarceCoins = new EnumMap<>(Denomination.class);
        scarceCoins.put(Denomination.QUARTER, 1);
        scarceCoins.put(Denomination.DIME, 5);

        VendingMachine greedyMachine = new VendingMachine(
                List.of(new Slot(water, 5)), scarceCoins, new GreedyChangeStrategy());
        VendingMachine optimalMachine = new VendingMachine(
                List.of(new Slot(water, 5)), scarceCoins, new OptimalChangeStrategy());

        // Paying with a single $1 bill keeps the quarter/dime inventory
        // exactly as seeded - the payment itself doesn't add any coins
        // that could bail out the change calculation.
        greedyMachine.insertMoney(Denomination.ONE_DOLLAR);
        try {
            greedyMachine.selectProduct("B1");
        } catch (InsufficientChangeException e) {
            System.out.println("Greedy strategy failed: " + e.getMessage() + " (refunded: " + e.refund() + ")");
        }

        optimalMachine.insertMoney(Denomination.ONE_DOLLAR);
        DispenseResult optimalResult = optimalMachine.selectProduct("B1");
        System.out.println("Optimal strategy succeeded with the SAME inventory - change: " + optimalResult.change());
    }
}
