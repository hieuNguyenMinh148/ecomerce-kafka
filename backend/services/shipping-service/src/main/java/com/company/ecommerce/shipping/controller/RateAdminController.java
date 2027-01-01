package com.company.ecommerce.shipping.controller;

import com.company.ecommerce.common.security.Authz;
import com.company.ecommerce.shipping.dto.request.RateRequest;
import com.company.ecommerce.shipping.dto.response.RateResponse;
import com.company.ecommerce.shipping.mapper.ShippingMapper;
import com.company.ecommerce.shipping.service.ShippingFeeService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin/shipping/rates")
public class RateAdminController {

    private final ShippingFeeService fees;
    private final ShippingMapper mapper;

    public RateAdminController(ShippingFeeService fees, ShippingMapper mapper) {
        this.fees = fees;
        this.mapper = mapper;
    }

    @GetMapping
    @PreAuthorize(Authz.SHIPPING_READ)
    public List<RateResponse> list() {
        return fees.listRates().stream().map(mapper::toResponse).toList();
    }

    /** Creates or updates the rate of one province (the name is normalized: "Hồ Chí Minh" = "ho chi minh"). */
    @PutMapping
    @PreAuthorize(Authz.SHIPPING_UPDATE)
    public RateResponse upsert(@Valid @RequestBody RateRequest request) {
        return mapper.toResponse(fees.upsertRate(request.province(), request.baseFee(), request.estimatedDays()));
    }
}
