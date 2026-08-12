package com.pramod.vendingmachine.state;

import com.pramod.vendingmachine.exception.*;
import com.pramod.vendingmachine.model.*;
import com.pramod.vendingmachine.service.VendingMachine;
import com.pramod.vendingmachine.strategy.ChangeCalculationStrategy;

import java.util.List;
import java.util.Optional;

public final class HasMoneyState implements VendingMachineState {

    public static final HasMoneyState INSTANCE = new HasMoneyState();

    private HasMoneyState() {
    }

    @Override
    public void insertMoney(VendingMachine machine, Denomination denomination) {
        machine.appendInsertedCoin(denomination); // stays HasMoney - just tops up the balance
    }

    @Override
    public DispenseResult selectProduct(VendingMachine machine, String productCode) {
        Slot slot = machine.requireSlot(productCode);
        Product product = slot.product();

        int balance = machine.currentBalance();
        if (balance < product.priceInCents()) {
            throw new InsufficientBalanceException(
                    "Need " + (product.priceInCents() - balance) + " more cents for " + product.name());
        }

        if (!slot.tryDecrement()) {
            List<Denomination> refund = machine.drainInsertedCoins();
            machine.setState(IdleState.INSTANCE);
            throw new OutOfStockException(product.name() + " is out of stock - refunded", refund);
        }

        List<Denomination> insertedCoins = machine.drainInsertedCoins();
        machine.addCoinsToInventory(insertedCoins); // the customer's coins are now part of the machine's own reserve

        int changeOwed = balance - product.priceInCents();
        ChangeCalculationStrategy changeStrategy = machine.changeStrategy();
        Optional<List<Denomination>> change = changeStrategy.calculateChange(changeOwed, machine.coinInventorySnapshot());

        if (change.isEmpty()) {
            // Can't make exact change - abort the whole sale and refund exactly what was inserted.
            machine.removeCoinsFromInventory(insertedCoins);
            slot.increment(1);
            machine.setState(IdleState.INSTANCE);
            throw new InsufficientChangeException(
                    "Unable to make change for " + product.name() + " - purchase cancelled and refunded", insertedCoins);
        }

        machine.removeCoinsFromInventory(change.get());
        machine.setState(IdleState.INSTANCE);
        return new DispenseResult(product, change.get());
    }

    @Override
    public List<Denomination> cancel(VendingMachine machine) {
        List<Denomination> refund = machine.drainInsertedCoins();
        machine.setState(IdleState.INSTANCE);
        return refund;
    }

    @Override
    public MachineStatus status() {
        return MachineStatus.HAS_MONEY;
    }
}
