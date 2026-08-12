package com.pramod.vendingmachine.model;

public enum Denomination {
    PENNY(1),
    NICKEL(5),
    DIME(10),
    QUARTER(25),
    ONE_DOLLAR(100),
    FIVE_DOLLARS(500);

    private final int valueInCents;

    Denomination(int valueInCents) {
        this.valueInCents = valueInCents;
    }

    public int valueInCents() {
        return valueInCents;
    }
}
