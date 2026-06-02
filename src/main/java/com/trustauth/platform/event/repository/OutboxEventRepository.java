package com.trustauth.platform.event.repository;

import com.trustauth.platform.event.entity.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

// TrustAuth | Module: event | Phase 4
@Repository
public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {
    
    List<OutboxEvent> findByStatusOrderByCreatedAtAsc(String status);

    long countByStatus(String status);
}
