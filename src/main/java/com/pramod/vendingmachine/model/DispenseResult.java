package com.pramod.vendingmachine.model;

import java.util.List;

public record DispenseResult(Product product, List<Denomination> change) {
}
