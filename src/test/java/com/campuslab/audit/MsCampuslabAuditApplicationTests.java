package com.campuslab.audit;

import com.campuslab.audit.messaging.BookingsEventListener;
import com.campuslab.audit.messaging.CatalogStockEventListener;
import com.campuslab.audit.messaging.EventoInvalidoException;
import com.campuslab.audit.repository.AuditEntryRepository;
import com.campuslab.audit.repository.StockAuditEntryRepository;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Carga el contexto completo con el perfil "test" (H2 en memoria, sin
 * Kafka) y ejercita los listeners directamente, sin pasar por el broker.
 */
@SpringBootTest
@ActiveProfiles("test")
class MsCampuslabAuditApplicationTests {

    private static final String EVENTO_RESERVA = """
            {"type":"RESERVA_APROBADA","eventId":"evt-audit-1","timestamp":"2026-10-19T10:00:00Z",
             "traceId":"t-1","correlationId":"reserva-5",
             "payload":{"reservaId":5,"recursoId":10,"usuarioSolicitanteId":20,"estado":"APROBADA",
                        "fechaInicio":"2026-10-20T10:00:00","campoNuevo":"se ignora"}}
            """;

    private static final String EVENTO_STOCK = """
            {"type":"STOCK_ACTUALIZADO","eventId":"evt-stock-1","timestamp":"2026-10-19T11:00:00Z",
             "traceId":"t-2","correlationId":"recurso-3",
             "payload":{"recursoId":3,"nombre":"Osciloscopio","tipo":"EQUIPO",
                        "stockAnterior":1,"stockActual":0,"agotado":true}}
            """;

    @Autowired
    private BookingsEventListener bookingsListener;

    @Autowired
    private CatalogStockEventListener stockListener;

    @Autowired
    private AuditEntryRepository repository;

    @Autowired
    private StockAuditEntryRepository stockRepository;

    @Autowired
    private ApplicationContext context;

    @Test
    void contextLoads_conErrorHandlerYDltDeAmbosTopicos() {
        assertThat(context.getBean(CommonErrorHandler.class)).isInstanceOf(DefaultErrorHandler.class);
        assertThat(context.getBeansOfType(NewTopic.class).values())
                .extracting(NewTopic::name)
                .contains("bookings.events.audit-svc.DLT", "catalog.stock.events.audit-svc.DLT");
    }

    @Test
    void eventoDeReservaRepetido_seGuardaUnaSolaVez() {
        bookingsListener.onMessage(registro("bookings.events", "5", EVENTO_RESERVA));
        bookingsListener.onMessage(registro("bookings.events", "5", EVENTO_RESERVA));

        assertThat(repository.findAll())
                .filteredOn(e -> "evt-audit-1".equals(e.getEventId()))
                .hasSize(1)
                .first()
                .satisfies(e -> {
                    assertThat(e.getReservaId()).isEqualTo(5L);
                    assertThat(e.getEstado()).isEqualTo("APROBADA");
                    assertThat(e.getPayloadJson()).contains("campoNuevo");
                });
    }

    @Test
    void eventoDeStock_seGuardaEnSuPropioHistorialConParticionYOffset() {
        stockListener.onMessage(registro("catalog.stock.events", "3", EVENTO_STOCK));
        stockListener.onMessage(registro("catalog.stock.events", "3", EVENTO_STOCK));

        assertThat(stockRepository.findAll())
                .filteredOn(e -> "evt-stock-1".equals(e.getEventId()))
                .singleElement()
                .satisfies(e -> {
                    assertThat(e.getRecursoId()).isEqualTo(3L);
                    assertThat(e.getStockAnterior()).isEqualTo(1);
                    assertThat(e.getStockActual()).isZero();
                    assertThat(e.isAgotado()).isTrue();
                    assertThat(e.getKafkaPartition()).isEqualTo(1);
                    assertThat(e.getKafkaOffset()).isEqualTo(42L);
                });
    }

    @Test
    void mensajeQueNoEsJson_lanzaEventoInvalidoParaQueVayaALaDlt() {
        assertThatThrownBy(() -> bookingsListener.onMessage(registro("bookings.events", "x", "no es json")))
                .isInstanceOf(EventoInvalidoException.class);
    }

    @Test
    void payloadSinReservaId_esRechazadoPorValidacion() {
        String sinReserva = """
                {"type":"RESERVA_CREADA","eventId":"evt-x","timestamp":"2026-10-19T10:00:00Z",
                 "payload":{"estado":"SOLICITADA"}}
                """;

        assertThatThrownBy(() -> bookingsListener.onMessage(registro("bookings.events", "x", sinReserva)))
                .isInstanceOf(EventoInvalidoException.class)
                .hasMessageContaining("reservaId");
        assertThat(repository.existsByEventId("evt-x")).isFalse();
    }

    @Test
    void stockNegativo_esRechazadoPorValidacion() {
        String negativo = EVENTO_STOCK.replace("\"stockActual\":0", "\"stockActual\":-4")
                .replace("evt-stock-1", "evt-stock-neg");

        assertThatThrownBy(() -> stockListener.onMessage(registro("catalog.stock.events", "3", negativo)))
                .isInstanceOf(EventoInvalidoException.class)
                .hasMessageContaining("stockActual");
    }

    @Test
    void eventoSinPayload_esRechazado() {
        String sinPayload = """
                {"type":"RESERVA_CREADA","eventId":"evt-y","timestamp":"2026-10-19T10:00:00Z","payload":null}
                """;

        assertThatThrownBy(() -> bookingsListener.onMessage(registro("bookings.events", "y", sinPayload)))
                .isInstanceOf(EventoInvalidoException.class);
    }

    private static ConsumerRecord<String, String> registro(String topico, String key, String valor) {
        return new ConsumerRecord<>(topico, 1, 42L, key, valor);
    }
}
