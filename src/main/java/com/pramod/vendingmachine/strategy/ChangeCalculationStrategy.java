package com.pramod.vendingmachine.strategy;

import com.pramod.vendingmachine.model.Denomination;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface ChangeCalculationStrategy {

    /**
     * @param amountInCents the change owed
     * @param availableCounts how many of each denomination the machine currently has
     * @return the denominations to hand back, or empty if no valid combination exists given the available inventory
     */
    Optional<List<Denomination>> calculateChange(int amountInCents, Map<Denomination, Integer> availableCounts);
}
