package com.company.ecommerce.notification.repository;

import com.company.ecommerce.notification.entity.OrderUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface OrderUserRepository extends JpaRepository<OrderUser, UUID> {
}
