package com.housingdata.collector.repository;

import com.housingdata.collector.model.SoldItem;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class InMemorySoldItemRepository implements SoldItemRepository {
    private final Map<String, SoldItem> soldItems = new LinkedHashMap<>();

    @Override
    public synchronized int saveAll(List<SoldItem> items) {
        int inserted = 0;
        for (SoldItem item : items) {
            if (!soldItems.containsKey(item.externalId())) {
                inserted++;
            }
            soldItems.put(item.externalId(), item);
        }
        return inserted;
    }

    @Override
    public synchronized List<SoldItem> findAll() {
        return new ArrayList<>(soldItems.values());
    }
}
