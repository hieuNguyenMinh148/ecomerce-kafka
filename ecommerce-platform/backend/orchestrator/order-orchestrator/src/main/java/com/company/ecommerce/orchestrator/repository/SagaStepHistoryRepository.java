package com.company.ecommerce.orchestrator.repository;

import com.company.ecommerce.orchestrator.entity.SagaStepHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SagaStepHistoryRepository extends JpaRepository<SagaStepHistory, Long> {

    List<SagaStepHistory> findBySagaIdOrderByCreatedAtAscIdAsc(UUID sagaId);
}
