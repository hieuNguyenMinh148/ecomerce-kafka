package com.company.ecommerce.notification.repository;

import com.company.ecommerce.notification.entity.Recipient;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface RecipientRepository extends JpaRepository<Recipient, UUID> {
}
