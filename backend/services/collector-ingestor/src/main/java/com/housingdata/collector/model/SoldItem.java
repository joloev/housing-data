package com.housingdata.collector.model;

import java.time.LocalDate;
import java.util.List;

public record SoldItem(
        String externalId,
        String sourceUrl,
        String saleType,
        String address,
        String objectType,
        String area,
        String municipality,
        long soldPriceSek,
        Long askingPriceSek,
        Long priceChangeSek,
        Double priceChangePercent,
        LocalDate soldDate,
        Double livingAreaSqm,
        Double rooms,
        Long monthlyFeeSek,
        Long operatingCostSekPerMonth,
        Integer buildYear,
        Double floor,
        String apartmentNumber,
        Integer daysForSale,
        Long pricePerSqmSek,
        String tenure,
        List<String> features,
        List<String> locationPath) {
}
