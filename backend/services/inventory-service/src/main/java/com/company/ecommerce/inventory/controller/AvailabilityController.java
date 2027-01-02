package com.company.ecommerce.inventory.controller;

import com.company.ecommerce.inventory.dto.response.AvailabilityResponse;
import com.company.ecommerce.inventory.service.StockQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Public availability for product pages. Exposes only the number of units that can be bought. */
@RestController
@RequestMapping("/api/inventory")
public class AvailabilityController {

    private final StockQueryService queries;

    public AvailabilityController(StockQueryService queries) {
        this.queries = queries;
    }

    @GetMapping("/availability")
    public List<AvailabilityResponse> availability(@RequestParam Set<UUID> ids) {
        return queries.availability(ids);
    }
}
