package com.campuslab.audit.messaging;

/**
 * El mensaje de Kafka no es JSON valido o no cumple el contrato del topico
 * (campos obligatorios ausentes, valores fuera de rango). Reintentar no lo
 * arregla: KafkaConsumerConfig la marca como no reintentable y el mensaje va
 * directo a la dead-letter topic.
 */
public class EventoInvalidoException extends IllegalArgumentException {

    public EventoInvalidoException(String message, Throwable cause) {
        super(message, cause);
    }

    public EventoInvalidoException(String message) {
        super(message);
    }
}
