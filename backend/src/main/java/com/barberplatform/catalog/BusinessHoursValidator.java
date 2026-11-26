package com.barberplatform.catalog;

import com.barberplatform.catalog.api.BusinessHourDayDto;
import com.barberplatform.shared.api.ApiException;
import org.springframework.http.HttpStatus;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

final class BusinessHoursValidator {

    private static final int DAYS_IN_WEEK = 7;
    private static final Pattern TIME_PATTERN = Pattern.compile("^(?:[01]\\d|2[0-3]):[0-5]\\d$");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");

    private BusinessHoursValidator() {
    }

    static List<ValidatedBusinessHourDay> validate(List<BusinessHourDayDto> days) {
        if (days == null || days.size() != DAYS_IN_WEEK) {
            throw invalidHours("Informe os 7 dias da semana (segunda a domingo) no expediente.");
        }

        Set<Integer> seenDays = new HashSet<>();
        List<ValidatedBusinessHourDay> validated = new ArrayList<>(DAYS_IN_WEEK);

        for (BusinessHourDayDto day : days) {
            if (day == null || day.dayOfWeek() == null || day.dayOfWeek() < 1 || day.dayOfWeek() > 7) {
                throw invalidHours("Os dias do expediente devem ir de 1 (segunda) a 7 (domingo).");
            }
            if (!seenDays.add(day.dayOfWeek())) {
                throw invalidHours("Não repita dias da semana no expediente.");
            }
            if (day.isOpen() == null) {
                throw invalidHours("Informe se cada dia está aberto ou fechado.");
            }

            if (!day.isOpen()) {
                validated.add(new ValidatedBusinessHourDay(day.dayOfWeek(), false, null, null, null, null));
                continue;
            }

            LocalTime openTime = parseRequiredTime(
                    day.openTime(),
                    "Informe os horários de abertura e fechamento para todos os dias abertos."
            );
            LocalTime closeTime = parseRequiredTime(
                    day.closeTime(),
                    "Informe os horários de abertura e fechamento para todos os dias abertos."
            );
            if (!openTime.isBefore(closeTime)) {
                throw invalidHours("O horário de fechamento deve ser posterior ao de abertura.");
            }

            LocalTime breakStart = parseOptionalTime(day.breakStartTime());
            LocalTime breakEnd = parseOptionalTime(day.breakEndTime());
            if ((breakStart == null) != (breakEnd == null)) {
                throw invalidHours("Informe início e fim do intervalo ou deixe ambos em branco.");
            }
            if (breakStart != null && (!breakStart.isAfter(openTime)
                    || !breakStart.isBefore(breakEnd)
                    || !breakEnd.isBefore(closeTime))) {
                throw invalidHours("O intervalo deve começar após a abertura e terminar antes do fechamento.");
            }

            validated.add(new ValidatedBusinessHourDay(
                    day.dayOfWeek(),
                    true,
                    openTime,
                    closeTime,
                    breakStart,
                    breakEnd
            ));
        }

        validated.sort(Comparator.comparingInt(ValidatedBusinessHourDay::dayOfWeek));
        return List.copyOf(validated);
    }

    static List<BusinessHourDayDto> toDtos(List<ValidatedBusinessHourDay> days) {
        return days.stream()
                .map(day -> new BusinessHourDayDto(
                        day.dayOfWeek(),
                        day.isOpen(),
                        formatTime(day.openTime()),
                        formatTime(day.closeTime()),
                        formatTime(day.breakStartTime()),
                        formatTime(day.breakEndTime())
                ))
                .toList();
    }

    static List<BusinessHourDayDto> defaultSuggestion() {
        List<BusinessHourDayDto> defaults = new ArrayList<>(DAYS_IN_WEEK);
        for (int day = 1; day <= 5; day++) {
            defaults.add(new BusinessHourDayDto(day, true, "09:00", "19:00", null, null));
        }
        defaults.add(new BusinessHourDayDto(6, true, "09:00", "17:00", null, null));
        defaults.add(new BusinessHourDayDto(7, false, null, null, null, null));
        return List.copyOf(defaults);
    }

    static String formatTime(LocalTime time) {
        return time == null ? null : time.format(TIME_FORMATTER);
    }

    private static LocalTime parseRequiredTime(String raw, String missingMessage) {
        if (raw == null || raw.isBlank()) {
            throw invalidHours(missingMessage);
        }
        return parseStrictTime(raw);
    }

    private static LocalTime parseOptionalTime(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return parseStrictTime(raw);
    }

    private static LocalTime parseStrictTime(String raw) {
        String trimmed = raw.trim();
        if (!TIME_PATTERN.matcher(trimmed).matches()) {
            throw invalidHours("Informe os horários no formato HH:mm (ex.: 09:00).");
        }
        return LocalTime.parse(trimmed, TIME_FORMATTER);
    }

    private static ApiException invalidHours(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_BUSINESS_HOURS", message);
    }

    record ValidatedBusinessHourDay(
            int dayOfWeek,
            boolean isOpen,
            LocalTime openTime,
            LocalTime closeTime,
            LocalTime breakStartTime,
            LocalTime breakEndTime
    ) {
    }
}
