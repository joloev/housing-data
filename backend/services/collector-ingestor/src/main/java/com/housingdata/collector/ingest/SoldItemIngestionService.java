package com.housingdata.collector.ingest;

import com.housingdata.collector.repository.SoldItemRepository;

public final class SoldItemIngestionService {
    private final SoldItemCollector scraper;
    private final SoldItemRepository repository;

    public SoldItemIngestionService(SoldItemCollector scraper, SoldItemRepository repository) {
        this.scraper = scraper;
        this.repository = repository;
    }

    public int ingestSoldItems() {
        SoldItemCollector.ScrapeResult result = scraper.scrapeSoldItems(repository::saveAll);
        return result.totalInserted();
    }
}
