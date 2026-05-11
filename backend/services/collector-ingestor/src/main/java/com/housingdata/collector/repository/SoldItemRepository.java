package com.housingdata.collector.repository;

import com.housingdata.collector.model.SoldItem;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

public interface SoldItemRepository {
    int saveAll(List<SoldItem> soldItems);

    List<SoldItem> findAll();

    default String findAllAsJson() {
        return findAll().stream()
                .map(SoldItemRepository::toJson)
                .collect(Collectors.joining(",", "[", "]"));
    }

    private static String toJson(SoldItem item) {
        return "{"
                + "\"externalId\":\"" + escape(item.externalId()) + "\","
                + "\"sourceUrl\":\"" + escape(item.sourceUrl()) + "\","
                + "\"saleType\":" + stringOrNull(item.saleType()) + ","
                + "\"address\":\"" + escape(item.address()) + "\","
                + "\"objectType\":" + stringOrNull(item.objectType()) + ","
                + "\"area\":" + stringOrNull(item.area()) + ","
                + "\"municipality\":\"" + escape(item.municipality()) + "\","
                + "\"soldPriceSek\":" + item.soldPriceSek() + ","
                + "\"askingPriceSek\":" + numberOrNull(item.askingPriceSek()) + ","
                + "\"priceChangeSek\":" + numberOrNull(item.priceChangeSek()) + ","
                + "\"priceChangePercent\":" + numberOrNull(item.priceChangePercent()) + ","
                + "\"soldDate\":" + dateOrNull(item.soldDate()) + ","
                + "\"livingAreaSqm\":" + numberOrNull(item.livingAreaSqm()) + ","
                + "\"rooms\":" + numberOrNull(item.rooms()) + ","
                + "\"monthlyFeeSek\":" + numberOrNull(item.monthlyFeeSek()) + ","
                + "\"operatingCostSekPerMonth\":" + numberOrNull(item.operatingCostSekPerMonth()) + ","
                + "\"buildYear\":" + numberOrNull(item.buildYear()) + ","
                + "\"floor\":" + numberOrNull(item.floor()) + ","
                + "\"apartmentNumber\":" + stringOrNull(item.apartmentNumber()) + ","
                + "\"daysForSale\":" + numberOrNull(item.daysForSale()) + ","
                + "\"pricePerSqmSek\":" + numberOrNull(item.pricePerSqmSek()) + ","
                + "\"tenure\":" + stringOrNull(item.tenure()) + ","
                + "\"features\":" + stringArray(item.features()) + ","
                + "\"locationPath\":" + stringArray(item.locationPath())
                + "}";
    }

    private static String stringOrNull(String value) {
        if (value == null) {
            return "null";
        }
        return "\"" + escape(value) + "\"";
    }

    private static String numberOrNull(Number value) {
        if (value == null) {
            return "null";
        }
        return value.toString();
    }

    private static String dateOrNull(LocalDate value) {
        if (value == null) {
            return "null";
        }
        return "\"" + value + "\"";
    }

    private static String stringArray(List<String> values) {
        if (values == null) {
            return "[]";
        }
        return values.stream()
                .map(value -> "\"" + escape(value) + "\"")
                .collect(Collectors.joining(",", "[", "]"));
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
