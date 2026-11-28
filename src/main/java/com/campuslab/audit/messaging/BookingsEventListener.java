package com.campuslab.audit.messaging;

import com.campuslab.audit.dto.event.ReservaEventPayloadDTO;
import com.campuslab.audit.service.AuditTimelineService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Adaptador de mensajeria: consume bookings.events (consumer group
 * audit-svc), convierte el mensaje en DTO tipado y validado, y delega en
 * {@link AuditTimelineService}. Si el mensaje es invalido o el registro
 * falla, propaga la excepcion: el DefaultErrorHandler de KafkaConsumerConfig
 * reintenta (si tiene sentido) y luego lo manda a la dead-letter topic.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class BookingsEventListener {

    private final EventParser parser;
    private final AuditTimelineService timelineService;

    @KafkaListener(
            id = "audit-bookings-events",
            topics = "${campuslab.kafka.topics.bookings-events}",
            groupId = "${spring.kafka.consumer.group-id}",
            autoStartup = "${campuslab.kafka.listener.auto-startup:true}")
    public void onMessage(ConsumerRecord<String, String> record) {
        EventParser.EventoRecibido<ReservaEventPayloadDTO> evento;
        try {
            evento = parser.parsear(record.value(), ReservaEventPayloadDTO.class);
        } catch (EventoInvalidoException ex) {
            log.error("Mensaje invalido en {}-{}@{} (key={}), se envia a la DLT: {}",
                    record.topic(), record.partition(), record.offset(), record.key(), ex.getMessage());
            throw ex;
        }

        log.debug("Procesando {} ({}) desde {}-{}@{}", evento.envelope().type(), evento.envelope().eventId(),
                record.topic(), record.partition(), record.offset());
        timelineService.registrarEventoReserva(evento.envelope(), evento.payload());
    }
}
