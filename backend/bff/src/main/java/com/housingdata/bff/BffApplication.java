package com.housingdata.bff;

import com.housingdata.bff.http.HttpJson;
import com.housingdata.bff.http.RouteHandler;
import com.housingdata.bff.services.CollectorDataClient;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.concurrent.Executors;

public final class BffApplication {
    private BffApplication() {
    }

    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        String collectorServiceUrl = System.getenv().getOrDefault("COLLECTOR_SERVICE_URL", "http://localhost:8081");

        CollectorDataClient collectorDataClient = new CollectorDataClient(collectorServiceUrl, Duration.ofSeconds(5));

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/health", RouteHandler.get(exchange -> HttpJson.write(exchange, 200, "{\"status\":\"ok\"}")));
        server.createContext("/api/sold-items", RouteHandler.get(exchange -> {
            String body = collectorDataClient.fetchSoldItems();
            HttpJson.write(exchange, 200, body);
        }));
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();

        System.out.printf("bff listening on port %d, collector service %s%n", port, collectorServiceUrl);
    }
}
