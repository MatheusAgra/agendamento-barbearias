package com.barberplatform.scheduling.api;

/**
 * Requisição para criação de bloqueio pontual na agenda da barbearia ou de um barbeiro.
 */
public record CreateTimeBlockRequest(
        String barberId,
        String startsAt,
        String endsAt,
        String date,
        String startTime,
        String endTime,
        String reason
) {
    public CreateTimeBlockRequest(String barberId, String startsAt, String endsAt, String reason) {
        this(barberId, startsAt, endsAt, null, null, null, reason);
    }
}
