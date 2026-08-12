package com.pramod.vendingmachine.state;

import com.pramod.vendingmachine.model.Denomination;
import com.pramod.vendingmachine.model.DispenseResult;
import com.pramod.vendingmachine.model.MachineStatus;
import com.pramod.vendingmachine.service.VendingMachine;

import java.util.List;

/**
 * The classic GoF State pattern: each concrete state decides for
 * itself what's legal and what happens next, rather than the machine
 * (the Context) branching on "if state == X". Compare this to how
 * every prior project in this series modeled lifecycle state - always
 * an enum with transition-legality checks centralized in the service
 * (e.g. {@code JobStatus}, {@code BookingStatus}, {@code OrderStatus}).
 * That approach works well when there are few states and the
 * transition rules are simple flags to check; the State pattern earns
 * its keep here because each of the three actions genuinely *means*
 * something different depending on which state you're in - inserting
 * money is a state transition in Idle but a no-op-transition top-up in
 * HasMoney, and that per-state behavioral difference is exactly what
 * polymorphic dispatch is for.
 */
public interface VendingMachineState {

    void insertMoney(VendingMachine machine, Denomination denomination);

    DispenseResult selectProduct(VendingMachine machine, String productCode);

    List<Denomination> cancel(VendingMachine machine);

    MachineStatus status();
}
