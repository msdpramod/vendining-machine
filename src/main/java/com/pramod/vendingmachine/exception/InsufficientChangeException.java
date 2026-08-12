package com.pramod.vendingmachine.exception;

import com.pramod.vendingmachine.model.Denomination;

import java.util.List;

public class InsufficientChangeException extends RuntimeException {

    private final List<Denomination> refund;

    public InsufficientChangeException(String message, List<Denomination> refund) {
        super(message);
        this.refund = List.copyOf(refund);
    }

    /** The exact coins the caller inserted, refunded since the sale couldn't be completed. */
    public List<Denomination> refund() {
        return refund;
    }
}
