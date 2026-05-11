package com.housingdata.collector.http;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;

public final class RouteHandler {
    private RouteHandler() {
    }

    public static HttpHandler get(ExchangeAction action) {
        return method("GET", action);
    }

    public static HttpHandler post(ExchangeAction action) {
        return method("POST", action);
    }

    private static HttpHandler method(String method, ExchangeAction action) {
        return exchange -> {
            if (!method.equals(exchange.getRequestMethod())) {
                HttpJson.write(exchange, 405, "{\"error\":\"method_not_allowed\"}");
                return;
            }
            try {
                action.handle(exchange);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                HttpJson.write(exchange, 500, "{\"error\":\"request_interrupted\"}");
            } catch (RuntimeException exception) {
                exception.printStackTrace();
                HttpJson.write(exchange, 500, "{\"error\":\"internal_server_error\"}");
            }
        };
    }

    @FunctionalInterface
    public interface ExchangeAction {
        void handle(HttpExchange exchange) throws IOException, InterruptedException;
    }
}
