-- ============================================================
-- V3__create_audit_stock_events_table.sql
-- Historial de cambios de stock/cupo del catalogo, consumido de Kafka
-- (topico catalog.stock.events, publicado por ms-campuslab-catalog).
-- Tabla aparte de AUDIT_ENTRIES: esos eventos no pertenecen a una reserva.
-- Motor: Oracle Database
-- ============================================================

CREATE SEQUENCE AUDIT_STOCK_EVENTS_SEQ
    START WITH 1
    INCREMENT BY 1
    NOCACHE
    NOCYCLE;

CREATE TABLE AUDIT_STOCK_EVENTS (
    ID                  NUMBER(19)      DEFAULT AUDIT_STOCK_EVENTS_SEQ.NEXTVAL NOT NULL,
    EVENT_ID            VARCHAR2(64)    NOT NULL,
    EVENT_TYPE          VARCHAR2(40)    NOT NULL,
    RECURSO_ID          NUMBER(19)      NOT NULL,
    NOMBRE_RECURSO      VARCHAR2(200),
    TIPO_RECURSO        VARCHAR2(20),
    STOCK_ANTERIOR      NUMBER(10),
    STOCK_ACTUAL        NUMBER(10),
    AGOTADO             NUMBER(1)       DEFAULT 0 NOT NULL,
    TRACE_ID            VARCHAR2(64),
    KAFKA_PARTITION     NUMBER(10),
    KAFKA_OFFSET        NUMBER(19),
    EVENT_TIMESTAMP     TIMESTAMP       NOT NULL,
    RECIBIDO_EN         TIMESTAMP       NOT NULL,
    CONSTRAINT PK_AUDIT_STOCK_EVENTS PRIMARY KEY (ID),
    -- Idempotencia ante reentregas de Kafka (at-least-once)
    CONSTRAINT UQ_AUDIT_STOCK_EVENTS_EVENT_ID UNIQUE (EVENT_ID)
);

CREATE INDEX IX_AUDIT_STOCK_RECURSO_ID ON AUDIT_STOCK_EVENTS (RECURSO_ID);
CREATE INDEX IX_AUDIT_STOCK_TIMESTAMP  ON AUDIT_STOCK_EVENTS (EVENT_TIMESTAMP);

COMMENT ON TABLE AUDIT_STOCK_EVENTS IS 'Cambios de stock/cupo de recursos del catalogo, consumidos de Kafka (catalog.stock.events)';
