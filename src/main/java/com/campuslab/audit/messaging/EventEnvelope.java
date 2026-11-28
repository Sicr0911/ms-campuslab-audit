package com.campuslab.audit.messaging;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/**
 * Sobre comun de los eventos de Kafka del proyecto (bookings.events y
 * catalog.stock.events). El payload se deja como JsonNode y EventParser lo
 * convierte al DTO tipado de cada topico.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EventEnvelope(
        @NotBlank String type,
        @NotBlank String eventId,
        @NotNull Instant timestamp,
        String traceId,
        String correlationId,
        @NotNull JsonNode payload
) {
}
