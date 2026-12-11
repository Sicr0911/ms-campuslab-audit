package com.campuslab.audit.dto.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * Payload tipado de catalog.stock.events (contrato publicado por
 * ms-campuslab-catalog).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record StockEventPayloadDTO(
        @NotNull @Positive Long recursoId,
        String nombre,
        String tipo,
        @Min(0) Integer stockAnterior,
        @NotNull @Min(0) Integer stockActual,
        boolean agotado
) {
}
