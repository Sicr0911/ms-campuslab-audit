package com.campuslab.audit.messaging;

import com.campuslab.audit.dto.event.StockEventPayloadDTO;
import com.campuslab.audit.service.AuditTimelineService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Adaptador de mensajeria: consume catalog.stock.events (consumer group
 * audit-svc) y delega el registro del cambio de stock en
 * {@link AuditTimelineService}. Mismo manejo de errores que
 * BookingsEventListener (reintentos + DLT propia del topico).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class CatalogStockEventListener {

    private final EventParser parser;
    private final AuditTimelineService timelineService;

    @KafkaListener(
            id = "audit-catalog-stock-events",
            topics = "${campuslab.kafka.topics.catalog-stock-events}",
            groupId = "${spring.kafka.consumer.group-id}",
            autoStartup = "${campuslab.kafka.listener.auto-startup:true}")
    public void onMessage(ConsumerRecord<String, String> record) {
        EventParser.EventoRecibido<StockEventPayloadDTO> evento;
        try {
            evento = parser.parsear(record.value(), StockEventPayloadDTO.class);
        } catch (EventoInvalidoException ex) {
            log.error("Mensaje invalido en {}-{}@{} (key={}), se envia a la DLT: {}",
                    record.topic(), record.partition(), record.offset(), record.key(), ex.getMessage());
            throw ex;
        }

        timelineService.registrarCambioDeStock(evento.envelope(), evento.payload(),
                record.partition(), record.offset());
    }
}
