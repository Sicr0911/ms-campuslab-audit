package com.campuslab.audit.dto;

import com.campuslab.audit.model.StockAuditEntry;

import java.time.Instant;

/** Fila del historial de stock (GET /api/audit/stock). */
public record StockAuditEntryResponseDTO(
        Long id,
        String eventId,
        String eventType,
        Long recursoId,
        String nombreRecurso,
        String tipoRecurso,
        Integer stockAnterior,
        Integer stockActual,
        boolean agotado,
        Instant eventTimestamp,
        Instant recibidoEn
) {

    public static StockAuditEntryResponseDTO fromEntity(StockAuditEntry e) {
        return new StockAuditEntryResponseDTO(
                e.getId(),
                e.getEventId(),
                e.getEventType(),
                e.getRecursoId(),
                e.getNombreRecurso(),
                e.getTipoRecurso(),
                e.getStockAnterior(),
                e.getStockActual(),
                e.isAgotado(),
                e.getEventTimestamp(),
                e.getRecibidoEn());
    }
}
