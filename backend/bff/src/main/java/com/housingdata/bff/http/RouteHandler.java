package com.housingdata.bff.http;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;

public final class RouteHandler {
    private RouteHandler() {
    }

    public static HttpHandler get(ExchangeAction action) {
        return exchange -> {
            if (!"GET".equals(exchange.getRequestMethod())) {
                HttpJson.write(exchange, 405, "{\"error\":\"method_not_allowed\"}");
                return;
            }
            try {
                action.handle(exchange);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                HttpJson.write(exchange, 500, "{\"error\":\"request_interrupted\"}");
            }
        };
    }

    @FunctionalInterface
    public interface ExchangeAction {
        void handle(HttpExchange exchange) throws IOException, InterruptedException;
    }
}
