package com.pramod.vendingmachine.strategy;

import com.pramod.vendingmachine.model.Denomination;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A bounded coin-change search: unlike the textbook unbounded coin-change
 * problem, each denomination here has a limited count, so this can't be
 * solved by a simple greedy pass or a plain unbounded-coin DP. Searches
 * denominations largest-first (biasing toward fewer coins, though not
 * guaranteeing the mathematical minimum) and backtracks whenever a
 * choice leads to a dead end - so unlike {@code GreedyChangeStrategy},
 * committing to some quarters and then finding no way to finish doesn't
 * end the search; it just means backtracking to try fewer quarters.
 * Failed (index, remaining) states are memoized so the same dead end
 * isn't re-explored on every backtrack.
 */
public final class OptimalChangeStrategy implements ChangeCalculationStrategy {

    @Override
    public Optional<List<Denomination>> calculateChange(int amountInCents, Map<Denomination, Integer> availableCounts) {
        List<Denomination> sorted = Arrays.stream(Denomination.values())
                .sorted(Comparator.comparingInt(Denomination::valueInCents).reversed())
                .toList();

        Map<Denomination, Integer> remainingCounts = new EnumMap<>(Denomination.class);
        for (Denomination denomination : sorted) {
            remainingCounts.put(denomination, availableCounts.getOrDefault(denomination, 0));
        }

        List<Denomination> result = new ArrayList<>();
        Map<Long, Boolean> knownDeadEnds = new HashMap<>();

        if (search(sorted, 0, amountInCents, remainingCounts, result, knownDeadEnds)) {
            return Optional.of(result);
        }
        return Optional.empty();
    }

    private boolean search(List<Denomination> denominations, int index, int remaining,
                            Map<Denomination, Integer> counts, List<Denomination> result,
                            Map<Long, Boolean> knownDeadEnds) {
        if (remaining == 0) {
            return true;
        }
        if (index >= denominations.size()) {
            return false;
        }

        long stateKey = ((long) index << 32) | (remaining & 0xFFFFFFFFL);
        if (Boolean.FALSE.equals(knownDeadEnds.get(stateKey))) {
            return false;
        }

        Denomination denomination = denominations.get(index);
        int value = denomination.valueInCents();
        int maxUsable = Math.min(counts.get(denomination), remaining / value);

        for (int use = maxUsable; use >= 0; use--) {
            int newRemaining = remaining - use * value;
            counts.put(denomination, counts.get(denomination) - use);
            for (int i = 0; i < use; i++) {
                result.add(denomination);
            }

            if (search(denominations, index + 1, newRemaining, counts, result, knownDeadEnds)) {
                return true;
            }

            for (int i = 0; i < use; i++) {
                result.remove(result.size() - 1);
            }
            counts.put(denomination, counts.get(denomination) + use);
        }

        knownDeadEnds.put(stateKey, false);
        return false;
    }
}
