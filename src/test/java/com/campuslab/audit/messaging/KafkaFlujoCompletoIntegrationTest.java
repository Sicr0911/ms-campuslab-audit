package com.campuslab.audit.messaging;

import com.campuslab.audit.repository.AuditEntryRepository;
import com.campuslab.audit.repository.StockAuditEntryRepository;
import com.campuslab.audit.service.AuditTimelineService;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.ConsumerGroupDescription;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Prueba de integracion REAL de punta a punta: broker Kafka embebido +
 * listeners de audit arrancados + H2. Verifica consumo de ambos topicos,
 * validacion, reintentos, DLT y el consumer group audit-svc.
 */
@SpringBootTest(properties = {
        "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}",
        "campuslab.kafka.listener.auto-startup=true",
        "spring.kafka.admin.auto-create=true",
        "campuslab.kafka.dlt.replicas=1",
        "campuslab.kafka.retry.initial-interval-ms=200"
})
@ActiveProfiles("test")
@EmbeddedKafka(partitions = 3, topics = {"bookings.events", "catalog.stock.events"})
@DirtiesContext
class KafkaFlujoCompletoIntegrationTest {

    @Autowired
    private EmbeddedKafkaBroker broker;

    @Autowired
    private AuditEntryRepository auditRepository;

    @Autowired
    private StockAuditEntryRepository stockRepository;

    @SpyBean
    private AuditTimelineService timelineService;

    @Test
    void flujoCompleto_ambosTopicos_reintentos_y_DLT() throws Exception {
        // Fallo transitorio simulado (ej. Oracle caido) solo para este evento
        doThrow(new IllegalStateException("Oracle no disponible (simulado)"))
                .when(timelineService)
                .registrarEventoReserva(argThat(e -> e != null && "evt-falla".equals(e.eventId())), any());

        try (KafkaProducer<String, String> producer = productor()) {
            // 1) payload corrupto: no es JSON -> DLT sin reintentos
            enviar(producer, "bookings.events", "90", "esto no es json");
            // 2) payload que no cumple el contrato (sin reservaId) -> DLT sin reintentos
            enviar(producer, "bookings.events", "91", evento("evt-sin-reserva", "RESERVA_CREADA",
                    "{\"estado\":\"SOLICITADA\"}"));
            // 3) error transitorio -> 3 reintentos y luego DLT
            enviar(producer, "bookings.events", "92", evento("evt-falla", "RESERVA_CREADA",
                    "{\"reservaId\":92,\"estado\":\"SOLICITADA\"}"));
            // 4) eventos validos de ambos topicos, DESPUES de los defectuosos
            enviar(producer, "bookings.events", "93", evento("evt-ok-1", "RESERVA_CREADA",
                    "{\"reservaId\":93,\"recursoId\":3,\"usuarioSolicitanteId\":7,\"estado\":\"SOLICITADA\"}"));
            enviar(producer, "bookings.events", "93", evento("evt-ok-2", "RESERVA_APROBADA",
                    "{\"reservaId\":93,\"recursoId\":3,\"usuarioSolicitanteId\":7,\"estado\":\"APROBADA\",\"aprobadoPor\":1}"));
            enviar(producer, "catalog.stock.events", "3", evento("evt-stock-ok", "STOCK_ACTUALIZADO",
                    "{\"recursoId\":3,\"nombre\":\"Osciloscopio\",\"tipo\":\"EQUIPO\",\"stockAnterior\":2,\"stockActual\":1,\"agotado\":false}"));
            // 5) evento de stock invalido -> DLT del topico de stock
            enviar(producer, "catalog.stock.events", "4", evento("evt-stock-malo", "STOCK_ACTUALIZADO",
                    "{\"recursoId\":4,\"stockActual\":-1}"));
        }

        // Los validos se procesan aunque antes hubo mensajes defectuosos
        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> {
            assertThat(auditRepository.existsByEventId("evt-ok-1")).isTrue();
            assertThat(auditRepository.existsByEventId("evt-ok-2")).isTrue();
            assertThat(stockRepository.existsByEventId("evt-stock-ok")).isTrue();
        });
        System.out.println("[EVIDENCIA] timeline reserva 93 = " + auditRepository.findAll().stream()
                .filter(e -> Long.valueOf(93).equals(e.getReservaId()))
                .map(e -> e.getEventType() + "/" + e.getEstado()).toList());
        System.out.println("[EVIDENCIA] historial stock = " + stockRepository.findAll().stream()
                .map(e -> "recurso " + e.getRecursoId() + ": " + e.getStockAnterior() + "->" + e.getStockActual()
                        + " (particion " + e.getKafkaPartition() + ", offset " + e.getKafkaOffset() + ")").toList());

        // Los 4 defectuosos terminan en la DLT de su topico, con headers de diagnostico
        List<ConsumerRecord<String, String>> enDlt = leerDlt(4);
        for (ConsumerRecord<String, String> r : enDlt) {
            System.out.println("[EVIDENCIA] DLT " + r.topic() + " key=" + r.key()
                    + " | original=" + header(r, "kafka_dlt-original-topic") + "-" + header(r, "kafka_dlt-original-partition")
                    + " | excepcion=" + header(r, "kafka_dlt-exception-cause-fqcn"));
        }
        assertThat(enDlt).extracting(ConsumerRecord::key).containsExactlyInAnyOrder("90", "91", "92", "4");
        assertThat(enDlt).filteredOn(r -> r.key().equals("4"))
                .singleElement().satisfies(r -> assertThat(r.topic()).isEqualTo("catalog.stock.events.audit-svc.DLT"));
        assertThat(enDlt).filteredOn(r -> !r.key().equals("4"))
                .allSatisfy(r -> assertThat(r.topic()).isEqualTo("bookings.events.audit-svc.DLT"));

        // Error transitorio: 1 intento + 3 reintentos = 4 llamadas
        verify(timelineService, times(4))
                .registrarEventoReserva(argThat(e -> e != null && "evt-falla".equals(e.eventId())), any());
        System.out.println("[EVIDENCIA] evt-falla se intento 4 veces (1 + 3 reintentos) antes de ir a la DLT");
        assertThat(auditRepository.existsByEventId("evt-falla")).isFalse();
        assertThat(auditRepository.existsByEventId("evt-sin-reserva")).isFalse();

        // Consumer group: 2 listeners x concurrencia 3 = 6 consumidores en audit-svc
        try (AdminClient admin = AdminClient.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG,
                broker.getBrokersAsString()))) {
            // Esperar a que termine el rebalanceo (los 6 consumidores se unen al grupo)
            ConsumerGroupDescription grupo = await().atMost(Duration.ofSeconds(30)).until(
                    () -> admin.describeConsumerGroups(List.of("audit-svc")).all().get().get("audit-svc"),
                    g -> g.state() == org.apache.kafka.common.ConsumerGroupState.STABLE);
            System.out.println("[EVIDENCIA] grupo audit-svc: estado=" + grupo.state()
                    + " asignador=" + grupo.partitionAssignor() + " miembros=" + grupo.members().size()
                    + " particiones=" + grupo.members().stream()
                    .flatMap(m -> m.assignment().topicPartitions().stream()).map(Object::toString).sorted().toList());
            assertThat(grupo.members()).hasSize(6);
            assertThat(grupo.partitionAssignor()).isEqualTo("cooperative-sticky");

            Set<String> topicos = admin.listTopics().names().get();
            System.out.println("[EVIDENCIA] topicos en el broker = " + topicos);
            assertThat(topicos).contains("bookings.events.audit-svc.DLT", "catalog.stock.events.audit-svc.DLT");
        }
    }

    private KafkaProducer<String, String> productor() {
        return new KafkaProducer<>(Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, broker.getBrokersAsString(),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class));
    }

    private static void enviar(KafkaProducer<String, String> producer, String topico, String key, String valor)
            throws Exception {
        producer.send(new ProducerRecord<>(topico, key, valor)).get();
    }

    private static String evento(String id, String tipo, String payload) {
        return """
                {"type":"%s","eventId":"%s","timestamp":"2026-11-28T10:00:00Z","traceId":"t","correlationId":"c",
                 "payload":%s}
                """.formatted(tipo, id, payload);
    }

    private List<ConsumerRecord<String, String>> leerDlt(int esperados) {
        List<ConsumerRecord<String, String>> leidos = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, broker.getBrokersAsString(),
                ConsumerConfig.GROUP_ID_CONFIG, "it-lector-dlt",
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class))) {
            consumer.subscribe(List.of("bookings.events.audit-svc.DLT", "catalog.stock.events.audit-svc.DLT"));
            await().atMost(Duration.ofSeconds(60)).until(() -> {
                consumer.poll(Duration.ofMillis(500)).forEach(leidos::add);
                return leidos.size() >= esperados;
            });
        }
        return leidos;
    }

    private static String header(ConsumerRecord<?, ?> r, String nombre) {
        Header h = r.headers().lastHeader(nombre);
        if (h == null) {
            return null;
        }
        // particion/offset vienen como enteros binarios; el resto como texto
        return nombre.endsWith("partition") ? String.valueOf(java.nio.ByteBuffer.wrap(h.value()).getInt())
                : new String(h.value(), StandardCharsets.UTF_8);
    }
}
