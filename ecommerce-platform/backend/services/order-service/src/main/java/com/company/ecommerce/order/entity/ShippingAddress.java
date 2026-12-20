package com.company.ecommerce.order.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Snapshot of the delivery address at order time (later address edits never change old orders). */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ShippingAddress {

    @Column(name = "ship_recipient_name", nullable = false, length = 150)
    private String recipientName;

    @Column(name = "ship_phone", nullable = false, length = 20)
    private String phone;

    @Column(name = "ship_address_line", nullable = false, length = 255)
    private String addressLine;

    @Column(name = "ship_ward", length = 100)
    private String ward;

    @Column(name = "ship_district", length = 100)
    private String district;

    @Column(name = "ship_province", nullable = false, length = 100)
    private String province;
}
