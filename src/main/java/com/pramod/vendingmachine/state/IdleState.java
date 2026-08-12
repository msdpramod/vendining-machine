package com.pramod.vendingmachine.state;

import com.pramod.vendingmachine.exception.InvalidStateException;
import com.pramod.vendingmachine.model.Denomination;
import com.pramod.vendingmachine.model.DispenseResult;
import com.pramod.vendingmachine.model.MachineStatus;
import com.pramod.vendingmachine.service.VendingMachine;

import java.util.List;

/** Stateless singleton - all transaction data (inserted coins) lives on the machine, not on the state object. */
public final class IdleState implements VendingMachineState {

    public static final IdleState INSTANCE = new IdleState();

    private IdleState() {
    }

    @Override
    public void insertMoney(VendingMachine machine, Denomination denomination) {
        machine.appendInsertedCoin(denomination);
        machine.setState(HasMoneyState.INSTANCE);
    }

    @Override
    public DispenseResult selectProduct(VendingMachine machine, String productCode) {
        throw new InvalidStateException("Insert money before selecting a product");
    }

    @Override
    public List<Denomination> cancel(VendingMachine machine) {
        throw new InvalidStateException("Nothing to cancel - no money has been inserted");
    }

    @Override
    public MachineStatus status() {
        return MachineStatus.IDLE;
    }
}
