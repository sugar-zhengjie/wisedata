package com.wisedata.core.analytics;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import org.springframework.scheduling.support.CronExpression;

public final class AnalyticsSchedules {

    private AnalyticsSchedules() {
    }

    public static LocalDateTime nextRun(String cron, String timezone) {
        ZoneId zone;
        try {
            zone = timezone == null || timezone.isBlank() ? ZoneId.systemDefault() : ZoneId.of(timezone);
        } catch (DateTimeException ex) {
            zone = ZoneId.systemDefault();
        }
        try {
            ZonedDateTime next = CronExpression.parse(cron).next(ZonedDateTime.now(zone));
            if (next == null) {
                return LocalDateTime.now().plusDays(1);
            }
            return next.withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
        } catch (IllegalArgumentException ex) {
            return LocalDateTime.now().plusDays(1);
        }
    }
}
