package com.housingdata.bff.services;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

public final class CollectorDataClient {
    private final URI soldItemsUri;
    private final HttpClient httpClient;
    private final Duration timeout;

    public CollectorDataClient(String serviceBaseUrl, Duration timeout) {
        this.soldItemsUri = URI.create(trimTrailingSlash(serviceBaseUrl) + "/sold-items");
        this.timeout = timeout;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(timeout)
                .build();
    }

    public String fetchSoldItems() throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(soldItemsUri)
                .timeout(timeout)
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            return "{\"error\":\"collector_service_unavailable\"}";
        }
        return response.body();
    }

    private static String trimTrailingSlash(String value) {
        if (value.endsWith("/")) {
            return value.substring(0, value.length() - 1);
        }
        return value;
    }
}
