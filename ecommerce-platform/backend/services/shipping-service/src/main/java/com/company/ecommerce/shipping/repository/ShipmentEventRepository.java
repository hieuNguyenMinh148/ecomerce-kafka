package com.company.ecommerce.shipping.repository;

import com.company.ecommerce.shipping.entity.ShipmentEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ShipmentEventRepository extends JpaRepository<ShipmentEvent, Long> {

    List<ShipmentEvent> findByShipmentIdOrderByCreatedAtAscIdAsc(UUID shipmentId);
}
