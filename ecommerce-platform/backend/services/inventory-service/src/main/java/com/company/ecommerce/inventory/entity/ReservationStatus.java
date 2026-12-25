package com.company.ecommerce.inventory.entity;

public enum ReservationStatus {
    RESERVED,
    CONFIRMED,
    RELEASED,
    EXPIRED,
    /** The order was cancelled after confirmation and the goods went back to available stock. */
    RESTOCKED
}
