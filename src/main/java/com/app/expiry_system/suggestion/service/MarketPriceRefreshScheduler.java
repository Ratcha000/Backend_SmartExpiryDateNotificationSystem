package com.app.expiry_system.suggestion.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Keeps market_price_snapshot up to date so menu-cost requests do not wait on the slow ministry API.
 */
@Component
public class MarketPriceRefreshScheduler {

    private static final Logger log = LoggerFactory.getLogger(MarketPriceRefreshScheduler.class);

    private final MenuCostService menuCostService;
    private final boolean refreshOnStartup;

    public MarketPriceRefreshScheduler(MenuCostService menuCostService,
                                       @Value("${app.market-price.refresh-on-startup:true}") boolean refreshOnStartup) {
        this.menuCostService = menuCostService;
        this.refreshOnStartup = refreshOnStartup;
    }

    @Scheduled(cron = "${app.market-price.refresh-cron:0 0 7,13 * * *}", zone = "Asia/Bangkok")
    public void refreshScheduled() {
        refresh();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void refreshOnStartup() {
        if (!refreshOnStartup) {
            return;
        }
        // Run off the startup thread: a full refresh takes minutes
        Thread.ofVirtual().name("market-price-startup-refresh").start(this::refresh);
    }

    private void refresh() {
        long start = System.currentTimeMillis();
        int refreshed = menuCostService.refreshStoredPrices();
        log.info("Market price refresh: {} products priced in {} s", refreshed,
                (System.currentTimeMillis() - start) / 1000);
    }
}
