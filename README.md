# Vending Machine — LLD Implementation

A complete, thread-safe vending machine built on the classic **GoF State
pattern**, with two change-making strategies that make a genuine,
constructed trade-off measurable.

## Problem Statement

Design and implement a **vending machine** that accepts coins/bills,
lets a customer select a product, dispenses it with correct change, and
handles every realistic failure mode (insufficient balance, out of
stock, unable to make exact change) without ever losing anyone's money.

### Functional Requirements

1. **Lifecycle**
   - The machine starts **idle**, waiting for the first coin.
   - Inserting money transitions it to **has-money**; further coins
     just top up the balance.
   - Selecting a product before any money has been inserted, or
     cancelling with nothing inserted, must both be rejected clearly.

2. **Purchasing**
   - Selecting a product the balance can't yet cover must be rejected
     without losing the inserted money — the machine stays in
     has-money, waiting for more coins.
   - Selecting a product with sufficient balance must dispense it,
     deduct it from inventory, compute correct change from the
     machine's own coin reserve, and return to idle.
   - Selecting an out-of-stock product, or an unrecognized product
     code, must be rejected — and if the product was out of stock,
     every coin the customer inserted must come back to them
     immediately, not require a separate "cancel" step.
   - If the machine has enough total *value* in change but can't
     assemble it from what it actually has of each specific
     denomination, the whole sale must be aborted and every inserted
     coin refunded exactly — inventory and stock changes made during
     the attempt must be fully rolled back.

3. **Cancelling**
   - A customer can cancel mid-transaction at any point after
     inserting money and get back exactly the coins they put in.

4. **Change-making**
   - How change is assembled from the machine's coin reserve must be
     swappable, since different approaches make genuinely different
     trade-offs under limited coin inventory (see design notes).

5. **Administration**
   - A technician can restock a product or refill coin reserves without
     needing to wait for an in-progress customer transaction to finish.

### Non-Functional Requirements

- **Thread safety**: a customer's whole interaction (insert coins,
  select a product) must behave as one atomic unit, even though it's
  several separate method calls — no other caller's actions may
  interleave partway through. Administrative operations (restock,
  refill), by contrast, must be able to proceed concurrently with an
  in-progress customer transaction.
- **Extensibility**: change-calculation is an independently swappable
  Strategy. State transition logic is not swappable — see design notes
  for why the State pattern, not a Strategy, is the right tool here.
- **No framework/persistence dependency**: purely in-memory, built on
  the JDK's own concurrency primitives.

### Out of Scope (for this implementation)

- Physical hardware concerns (coin acceptors, bill validators, jam
  detection).
- Multiple simultaneous "lanes" on one physical machine — a real
  vending machine has exactly one coin slot and one keypad, so this
  system models exactly one transaction at a time by design, not as a
  scalability limitation.
- Receipts, loyalty programs, or cashless/card payment (a `PaymentMethod`
  abstraction like the one in the sibling Blinkit/BookMyShow projects
  would layer on top without changing this design).
- Persisting machine state across a restart.

## Structure

```
src/main/java/com/pramod/vendingmachine/
├── VendingMachineApplication.java    # runnable demo (has a main method)
│
├── exception/                        # custom runtime exceptions
│   ├── InvalidStateException.java, NoSuchProductException.java
│   ├── OutOfStockException.java              # carries the refund
│   ├── InsufficientBalanceException.java
│   └── InsufficientChangeException.java      # carries the refund
│
├── model/                            # domain entities & enums
│   ├── Denomination.java, MachineStatus.java
│   ├── Product.java, Slot.java               # CAS-guarded inventory
│   └── DispenseResult.java
│
├── strategy/                         # pluggable behaviors (Strategy pattern)
│   └── ChangeCalculationStrategy.java, GreedyChangeStrategy.java,
│       OptimalChangeStrategy.java
│
├── state/                            # the GoF State pattern
│   └── VendingMachineState.java, IdleState.java, HasMoneyState.java
│
└── service/
    └── VendingMachine.java           # the aggregate root AND the State pattern's Context

src/test/java/com/pramod/vendingmachine/
├── VendingMachineTest.java           # JUnit 5 suite
└── ManualVerification.java           # plain-assertion runner (no JUnit needed)
```

## Flow of Implementation

```
├── Denomination.java, Product.java, Slot.java, MachineStatus.java, DispenseResult.java
├── ChangeCalculationStrategy.java, GreedyChangeStrategy.java,
│   OptimalChangeStrategy.java                                   # how change gets assembled
├── VendingMachineState.java, IdleState.java, HasMoneyState.java  # what's legal right now
├── InvalidStateException.java, NoSuchProductException.java,
│   OutOfStockException.java, InsufficientBalanceException.java,
│   InsufficientChangeException.java
├── VendingMachine.java           # the aggregate root / State pattern Context
└── VendingMachineApplication.java # runnable demo (has a main method)
```

This mirrors how the machine actually behaves: every customer-facing
call (`insertMoney`, `selectProduct`, `cancel`) on `VendingMachine`
(the Context) is delegated to whichever `VendingMachineState` is
currently active, which decides for itself what happens and what state
comes next — `HasMoneyState.selectProduct()` is where the real
transaction logic lives: check balance → reserve stock →
commit the inserted coins into the machine's reserve → try to make
change via `ChangeCalculationStrategy` → either dispense successfully
or fully roll back and refund, throwing one of the `exception/` types
at whichever step fails.

## Design notes (things an interviewer will probe)

- **This is the textbook GoF State pattern, and it's worth contrasting
  explicitly with how every prior project in this series modeled
  lifecycle state.** Every other project used a plain enum
  (`JobStatus`, `BookingStatus`, `OrderStatus`, ...) with transition
  legality checked centrally in the service. That approach is the right
  choice when there are many states with simple, uniform transition
  rules to check. Here, there are only two states, but each of the
  three actions genuinely *means something different* depending on
  which state you're in — `insertMoney` is a state transition in Idle
  but a same-state balance top-up in HasMoney — and that per-state
  *behavioral* difference, not just a legality check, is exactly what
  polymorphic dispatch (a `VendingMachineState` object per state,
  deciding for itself) is for. Both `IdleState` and `HasMoneyState` are
  stateless singletons - all transaction data (the inserted coins) lives
  on the Context (`VendingMachine`), not on the state objects, matching
  the classic GoF presentation of the pattern.

- **Two intentionally different locking tiers, and the difference is
  correct, not sloppy.** `insertMoney`/`selectProduct`/`cancel` are all
  `synchronized` on the whole machine - a single coarse lock. This is a
  deliberate contrast with e.g. the Meeting Scheduler's per-resource
  locks (which were fine-grained specifically because unrelated
  bookings *should* proceed concurrently): a physical vending machine
  only ever serves one transaction at a time, so full serialization
  here isn't a shortcut, it's the semantically correct match for the
  domain. Restocking and coin refills, by contrast, deliberately bypass
  that lock entirely and rely on `Slot`'s own independent
  `AtomicInteger`-based thread safety - a technician topping up a slot
  shouldn't have to wait for an unrelated customer's transaction to
  finish.

- **Two real concurrency bugs were found and fixed during development
  by actually stress-running the test suite, not by reasoning about the
  code alone** - worth walking through since both are genuinely
  instructive:
  1. `insertMoney` and `selectProduct` being individually
     `synchronized` does **not** make a *multi-call sequence* atomic.
     A test simulating concurrent customers doing insert→insert→select
     intermittently failed with a spurious `InsufficientBalanceException`,
     because another thread's `insertMoney` call could interleave
     between two of "the same session's" calls - the balance is shared
     machine state with no session boundary of its own. Fixed by adding
     `VendingMachine.purchase(coins, productCode)`, which holds the
     monitor (Java's `synchronized` is reentrant) across the *entire*
     insert-then-select sequence.
  2. Even after that fix, the same test intermittently failed a
     *different* way: a spurious `InvalidStateException: Nothing to
     cancel`. The cause was subtler - `OutOfStockException` didn't
     refund the inserted coins before being thrown (unlike
     `InsufficientChangeException`, which already did this correctly),
     so a failed purchase left the caller's coins sitting in *shared*
     state with no owner. In the gap between that failed `purchase()`
     call and a *separate*, later `cancel()` call meant to retrieve
     them, another thread's purchase attempt could interleave and touch
     that same ownerless coin pile. The fix was to make
     `OutOfStockException` also carry its refund and have
     `HasMoneyState` drain the coins and return to `IdleState`
     *atomically*, within the same call that detects the failure -
     exactly mirroring the pattern `InsufficientChangeException`
     already used. Once every "abort the transaction" failure mode
     refunds atomically within the same call rather than requiring a
     follow-up action, the whole class of bug disappears. Confirmed
     with 120+ consecutive clean stress runs after the fix.

- **Greedy change-making fails under limited coin inventory, and the
  test proves it with a real, constructed scenario, not an abstract
  denomination puzzle.** The textbook "greedy fails" counterexample
  uses artificial, non-canonical denominations (e.g. coins of 1, 3, 4
  needing 6). That's not how real currency works, so it wouldn't be a
  fair demonstration here. Instead, the constructed scenario is
  specific to *this domain*: with only `{1 quarter, 5 dimes}` available
  and 30 cents owed, greedy takes the quarter first, leaves 5 cents that
  can't be made from dimes, and fails outright - even though `{3 dimes}`
  is sitting right there. `OptimalChangeStrategy` (a backtracking search
  over the *bounded* coin-change problem, since each denomination has a
  limited count - not the textbook unbounded coin-change DP) finds it.
  Continues the "construct a concrete case where the naive approach is
  provably worse" technique used for Greedy vs. Sequential debt
  simplification in Splitwise and Nearest vs. Smartest dispatch in the
  Elevator project.

## Run the demo (no external dependencies)

```bash
javac -d out $(find src/main/java -name "*.java")
java -cp out com.pramod.vendingmachine.VendingMachineApplication
```

## Run the tests (requires Maven + internet access to Maven Central)

```bash
mvn test
```

## Run the demo via Maven

```bash
mvn compile exec:java
```
