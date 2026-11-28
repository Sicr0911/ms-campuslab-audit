package com.campuslab.audit.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Un cambio de stock/cupo de un recurso del catalogo (topico
 * catalog.stock.events). Guarda particion/offset de Kafka para poder
 * rastrear el mensaje original.
 */
@Entity
@Table(name = "AUDIT_STOCK_EVENTS")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockAuditEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "audit_stock_events_seq_gen")
    @SequenceGenerator(name = "audit_stock_events_seq_gen", sequenceName = "AUDIT_STOCK_EVENTS_SEQ", allocationSize = 1)
    @Column(name = "ID")
    private Long id;

    @Column(name = "EVENT_ID", nullable = false, unique = true, length = 64)
    private String eventId;

    @Column(name = "EVENT_TYPE", nullable = false, length = 40)
    private String eventType;

    @Column(name = "RECURSO_ID", nullable = false)
    private Long recursoId;

    @Column(name = "NOMBRE_RECURSO", length = 200)
    private String nombreRecurso;

    @Column(name = "TIPO_RECURSO", length = 20)
    private String tipoRecurso;

    @Column(name = "STOCK_ANTERIOR")
    private Integer stockAnterior;

    @Column(name = "STOCK_ACTUAL")
    private Integer stockActual;

    @Column(name = "AGOTADO", nullable = false)
    private boolean agotado;

    @Column(name = "TRACE_ID", length = 64)
    private String traceId;

    @Column(name = "KAFKA_PARTITION")
    private Integer kafkaPartition;

    @Column(name = "KAFKA_OFFSET")
    private Long kafkaOffset;

    @Column(name = "EVENT_TIMESTAMP", nullable = false)
    private Instant eventTimestamp;

    @Column(name = "RECIBIDO_EN", nullable = false, updatable = false)
    private Instant recibidoEn;

    @PrePersist
    protected void alCrear() {
        this.recibidoEn = Instant.now();
    }
}
