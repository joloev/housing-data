package com.housingdata.collector;

import com.housingdata.collector.http.HttpJson;
import com.housingdata.collector.http.RouteHandler;
import com.housingdata.collector.ingest.SoldItemCollector;
import com.housingdata.collector.ingest.SoldItemIngestionService;
import com.housingdata.collector.repository.InMemorySoldItemRepository;
import com.housingdata.collector.repository.JdbcSoldItemRepository;
import com.housingdata.collector.repository.SoldItemRepository;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.LocalDate;
import java.util.concurrent.Executors;

public final class CollectorIngestorApplication {
    private static final String DEFAULT_COLLECTOR_SOURCE_URL =
            "https://www.booli.se/sok/slutpriser?areaIds=883816&objectType=L%C3%A4genhet";
    private static final LocalDate DEFAULT_MIN_SOLD_DATE = LocalDate.parse("2023-01-01");
    private static final int DEFAULT_START_PAGE = 1;
    private static final int DEFAULT_MAX_PAGES = 1_200;
    private static final long DEFAULT_PAGE_DELAY_MILLIS = Duration.ofSeconds(2).toMillis();
    private static final long DEFAULT_DETAIL_DELAY_MILLIS = Duration.ofMillis(750).toMillis();

    private CollectorIngestorApplication() {
    }

    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8081"));
        String databaseUrl = System.getenv().getOrDefault("DATABASE_URL", "not-configured");
        String databaseUser = System.getenv().getOrDefault("DATABASE_USER", "");
        String databasePassword = System.getenv().getOrDefault("DATABASE_PASSWORD", "");
        String collectorSourceUrl = System.getenv().getOrDefault("COLLECTOR_SOURCE_URL", DEFAULT_COLLECTOR_SOURCE_URL);
        LocalDate minSoldDate = LocalDate.parse(System.getenv().getOrDefault("COLLECTOR_MIN_SOLD_DATE", DEFAULT_MIN_SOLD_DATE.toString()));
        int startPage = Integer.parseInt(System.getenv().getOrDefault("COLLECTOR_START_PAGE", Integer.toString(DEFAULT_START_PAGE)));
        int maxPages = Integer.parseInt(System.getenv().getOrDefault("COLLECTOR_MAX_PAGES", Integer.toString(DEFAULT_MAX_PAGES)));
        SoldItemCollector.DelayRange pageDelay = delayRange(
                "COLLECTOR_PAGE_DELAY",
                DEFAULT_PAGE_DELAY_MILLIS);
        SoldItemCollector.DelayRange detailDelay = delayRange(
                "COLLECTOR_DETAIL_DELAY",
                DEFAULT_DETAIL_DELAY_MILLIS);
        boolean autoIngest = Boolean.parseBoolean(System.getenv().getOrDefault("COLLECTOR_AUTO_INGEST", "false"));

        SoldItemRepository repository = createRepository(databaseUrl, databaseUser, databasePassword);
        SoldItemIngestionService ingestionService = new SoldItemIngestionService(
                new SoldItemCollector(collectorSourceUrl, minSoldDate, startPage, maxPages, pageDelay, detailDelay),
                repository);

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/health", RouteHandler.get(exchange -> HttpJson.write(exchange, 200, "{\"status\":\"ok\"}")));
        server.createContext("/sold-items", RouteHandler.get(exchange -> HttpJson.write(exchange, 200, repository.findAllAsJson())));
        server.createContext("/ingest", RouteHandler.post(exchange -> {
            int inserted = ingestionService.ingestSoldItems();
            HttpJson.write(exchange, 202, "{\"inserted\":" + inserted + "}");
        }));
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
        if (autoIngest) {
            Thread.startVirtualThread(() -> {
                try {
                    System.out.println("collector auto ingest starting");
                    int inserted = ingestionService.ingestSoldItems();
                    System.out.printf("collector auto ingest finished: inserted=%d%n", inserted);
                } catch (RuntimeException exception) {
                    System.err.println("collector auto ingest failed: " + exception.getMessage());
                    exception.printStackTrace();
                }
            });
        }

        System.out.printf(
                "collector-ingestor listening on port %d, database %s, collector source %s, min sold date %s, start page %d, max pages %d, page delay %d-%dms, detail delay %d-%dms, auto ingest %s%n",
                port,
                databaseUrl,
                collectorSourceUrl,
                minSoldDate,
                startPage,
                maxPages,
                pageDelay.minMillis(),
                pageDelay.maxMillis(),
                detailDelay.minMillis(),
                detailDelay.maxMillis(),
                autoIngest);
    }

    private static SoldItemCollector.DelayRange delayRange(String prefix, long defaultMillis) {
        String fixed = System.getenv().getOrDefault(prefix + "_MILLIS", Long.toString(defaultMillis));
        long min = Long.parseLong(System.getenv().getOrDefault(prefix + "_MIN_MILLIS", fixed));
        long max = Long.parseLong(System.getenv().getOrDefault(prefix + "_MAX_MILLIS", fixed));
        return new SoldItemCollector.DelayRange(min, max);
    }

    private static SoldItemRepository createRepository(String databaseUrl, String databaseUser, String databasePassword) {
        if (databaseUrl.startsWith("jdbc:postgresql:")) {
            return new JdbcSoldItemRepository(databaseUrl, databaseUser, databasePassword);
        }
        System.out.println("DATABASE_URL is not PostgreSQL; using in-memory sold-item repository");
        return new InMemorySoldItemRepository();
    }
}
