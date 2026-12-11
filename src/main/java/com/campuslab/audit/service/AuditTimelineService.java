package com.campuslab.audit.service;

import com.campuslab.audit.dto.event.ReservaEventPayloadDTO;
import com.campuslab.audit.dto.event.StockEventPayloadDTO;
import com.campuslab.audit.messaging.EventEnvelope;
import com.campuslab.audit.model.AuditEntry;
import com.campuslab.audit.model.StockAuditEntry;
import com.campuslab.audit.repository.AuditEntryRepository;
import com.campuslab.audit.repository.StockAuditEntryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Logica de dominio de la auditoria: registra en el timeline los eventos ya
 * validados que llegan de Kafka. No sabe nada de topicos, offsets ni
 * reintentos (eso es de los listeners y de KafkaConsumerConfig).
 *
 * Idempotente: Kafka entrega at-least-once, asi que un mismo evento puede
 * llegar mas de una vez (reintento, rebalanceo). Se descarta si su eventId
 * ya esta guardado; la constraint UNIQUE de EVENT_ID cubre la carrera entre
 * dos instancias que lo insertan a la vez.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuditTimelineService {

    private final AuditEntryRepository auditEntryRepository;
    private final StockAuditEntryRepository stockAuditEntryRepository;

    /** @return true si se guardo, false si era un duplicado */
    public boolean registrarEventoReserva(EventEnvelope envelope, ReservaEventPayloadDTO payload) {
        if (auditEntryRepository.existsByEventId(envelope.eventId())) {
            log.info("Evento {} ya registrado antes, se descarta (idempotencia).", envelope.eventId());
            return false;
        }

        AuditEntry entry = AuditEntry.builder()
                .eventId(envelope.eventId())
                .eventType(envelope.type())
                .reservaId(payload.reservaId())
                .recursoId(payload.recursoId())
                .usuarioId(payload.usuarioSolicitanteId())
                .estado(payload.estado())
                .traceId(envelope.traceId())
                .correlationId(envelope.correlationId())
                // JSON original tal como llego (incluye campos que este DTO no mapea)
                .payloadJson(envelope.payload().toString())
                .eventTimestamp(envelope.timestamp())
                .build();

        try {
            auditEntryRepository.saveAndFlush(entry);
        } catch (DataIntegrityViolationException ex) {
            log.info("Evento {} ya insertado por otra instancia (constraint EVENT_ID), se descarta.", envelope.eventId());
            return false;
        }
        log.info("Evento {} ({}) agregado al timeline de la reserva {}",
                envelope.type(), envelope.eventId(), payload.reservaId());
        return true;
    }

    /** @return true si se guardo, false si era un duplicado */
    public boolean registrarCambioDeStock(EventEnvelope envelope, StockEventPayloadDTO payload,
                                          Integer particion, Long offset) {
        if (stockAuditEntryRepository.existsByEventId(envelope.eventId())) {
            log.info("Evento de stock {} ya registrado antes, se descarta (idempotencia).", envelope.eventId());
            return false;
        }

        StockAuditEntry entry = StockAuditEntry.builder()
                .eventId(envelope.eventId())
                .eventType(envelope.type())
                .recursoId(payload.recursoId())
                .nombreRecurso(payload.nombre())
                .tipoRecurso(payload.tipo())
                .stockAnterior(payload.stockAnterior())
                .stockActual(payload.stockActual())
                .agotado(payload.agotado())
                .traceId(envelope.traceId())
                .kafkaPartition(particion)
                .kafkaOffset(offset)
                .eventTimestamp(envelope.timestamp())
                .build();

        try {
            stockAuditEntryRepository.saveAndFlush(entry);
        } catch (DataIntegrityViolationException ex) {
            log.info("Evento de stock {} ya insertado por otra instancia, se descarta.", envelope.eventId());
            return false;
        }
        log.info("Cambio de stock del recurso {} registrado: {} -> {} ({})",
                payload.recursoId(), payload.stockAnterior(), payload.stockActual(), envelope.eventId());
        return true;
    }
}
