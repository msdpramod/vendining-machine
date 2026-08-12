package com.pramod.vendingmachine.strategy;

import com.pramod.vendingmachine.model.Denomination;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Takes as many of the largest denomination as it can, then the next
 * largest, and so on. Fast and simple, and optimal for the abstract
 * unbounded coin-change problem with canonical currency - but this
 * machine's inventory is NOT unbounded: greedily spending a
 * denomination it needed later can leave it unable to finish making
 * change even when a valid combination exists using what's actually
 * available (see {@code OptimalChangeStrategy} and the paired test
 * that constructs exactly this scenario).
 */
public final class GreedyChangeStrategy implements ChangeCalculationStrategy {

    @Override
    public Optional<List<Denomination>> calculateChange(int amountInCents, Map<Denomination, Integer> availableCounts) {
        List<Denomination> sorted = Arrays.stream(Denomination.values())
                .sorted(Comparator.comparingInt(Denomination::valueInCents).reversed())
                .toList();

        List<Denomination> result = new ArrayList<>();
        int remaining = amountInCents;

        for (Denomination denomination : sorted) {
            int available = availableCounts.getOrDefault(denomination, 0);
            int maxUsable = Math.min(available, remaining / denomination.valueInCents());
            for (int i = 0; i < maxUsable; i++) {
                result.add(denomination);
            }
            remaining -= maxUsable * denomination.valueInCents();
        }

        return remaining == 0 ? Optional.of(result) : Optional.empty();
    }
}
