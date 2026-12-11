package com.campuslab.audit.repository;

import com.campuslab.audit.model.StockAuditEntry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockAuditEntryRepository extends JpaRepository<StockAuditEntry, Long> {

    boolean existsByEventId(String eventId);

    Page<StockAuditEntry> findByRecursoId(Long recursoId, Pageable pageable);
}
