package com.app.expiry_system.notification.service;

import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs every hour in the alert window (default 08:00–20:00 Bangkok). The first run of the day sends the digest;
 * later runs find it already sent and do nothing, which covers a server that was down at 08:00.
 */
@Component
public class ExpiryAlertScheduler {

    private static final Logger log = LoggerFactory.getLogger(ExpiryAlertScheduler.class);

    private final ExpiryAlertService expiryAlertService;
    private final boolean enabled;

    public ExpiryAlertScheduler(ExpiryAlertService expiryAlertService,
                                @Value("${app.expiry-alert.enabled:true}") boolean enabled) {
        this.expiryAlertService = expiryAlertService;
        this.enabled = enabled;
    }

    @Scheduled(cron = "${app.expiry-alert.cron:0 0 8-20 * * *}", zone = "Asia/Bangkok")
    public void runDailyExpiryAlerts() {
        if (!enabled) {
            return;
        }
        int created = expiryAlertService.sendDailyAlerts(LocalDate.now(ExpiryAlertService.ALERT_ZONE));
        if (created > 0) {
            log.info("Expiry alerts: created {} notifications", created);
        }
    }
}
