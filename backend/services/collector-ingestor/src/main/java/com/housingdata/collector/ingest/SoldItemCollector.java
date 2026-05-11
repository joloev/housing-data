package com.housingdata.collector.ingest;

import com.housingdata.collector.model.SoldItem;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SoldItemCollector {
    private static final Pattern LINK_PATTERN = Pattern.compile("<a\\b[^>]*href=\"([^\"]+)\"[^>]*>(.*?)</a>", Pattern.DOTALL);
    private static final Pattern DATE_PATTERN = Pattern.compile("\\b(\\d{4}-\\d{2}-\\d{2})\\b");
    private static final Pattern PRICE_PATTERN = Pattern.compile("\\b(\\d[\\d\\s\\u00a0]{2,})\\s*kr\\b");
    private static final Pattern EXTERNAL_ID_PATTERN = Pattern.compile("(\\d+)(?:/?(?:\\?|#)?[^/]*)?$");
    private static final Pattern DETAIL_HEADER_PATTERN = Pattern.compile(
            "#\\s+(.+?)\\s+(Lägenhet)\\s+·\\s+(.+?)\\s+·\\s+(.+?)\\s+Slutpris");
    private static final Pattern LISTING_HEADER_PATTERN = Pattern.compile(
            "\\b(?:Slutpris|Sista bud)\\s+(.+?)\\s+(Lägenhet)\\s+·\\s+(.+?)\\s+·\\s+(.+?)\\s+\\d");
    private static final String USER_AGENT =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";

    private final String sourceUrl;
    private final LocalDate minSoldDate;
    private final int startPage;
    private final int maxPages;
    private final DelayRange pageDelay;
    private final DelayRange detailDelay;
    private final HttpClient httpClient;

    public SoldItemCollector(
            String sourceUrl,
            LocalDate minSoldDate,
            int startPage,
            int maxPages,
            DelayRange pageDelay,
            DelayRange detailDelay) {
        this.sourceUrl = sourceUrl;
        this.minSoldDate = minSoldDate;
        this.startPage = startPage;
        this.maxPages = maxPages;
        this.pageDelay = pageDelay;
        this.detailDelay = detailDelay;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public List<SoldItem> scrapeSoldItems() {
        List<SoldItem> soldItems = new ArrayList<>();
        scrapeSoldItems(batch -> {
            soldItems.addAll(batch);
            return batch.size();
        });
        return soldItems;
    }

    public ScrapeResult scrapeSoldItems(SoldItemBatchHandler batchHandler) {
        List<SoldItem> soldItems = new ArrayList<>();
        int detailFailures = 0;
        int totalScraped = 0;
        int totalInserted = 0;
        int pagesScraped = 0;
        for (int page = startPage; page <= maxPages; page++) {
            List<ListingCandidate> pageCandidates = scrapePage(page);
            if (pageCandidates.isEmpty()) {
                System.out.printf("collector scrape page %d: no sold-item candidates, stopping%n", page);
                break;
            }

            boolean reachedOlderItems = false;
            int pageAdded = 0;
            int pageInserted = 0;
            int pageSkippedOlder = 0;
            int pageFailed = 0;
            List<SoldItem> pageItems = new ArrayList<>();
            System.out.printf(
                    "collector scrape page %d/%d: %d candidates discovered%n",
                    page,
                    maxPages,
                    pageCandidates.size());
            for (int index = 0; index < pageCandidates.size(); index++) {
                ListingCandidate candidate = pageCandidates.get(index);
                if (candidate.soldDate().isBefore(minSoldDate)) {
                    reachedOlderItems = true;
                    pageSkippedOlder++;
                } else {
                    try {
                        Optional<SoldItem> item = scrapeDetailItem(candidate, pageUri(page));
                        if (item.isPresent()) {
                            pageItems.add(item.get());
                            pageAdded++;
                            System.out.printf(
                                    "collector scrape page %d item %d/%d: scraped %s (%s)%n",
                                    page,
                                    index + 1,
                                    pageCandidates.size(),
                                    item.get().externalId(),
                                    item.get().soldDate());
                        } else {
                            pageFailed++;
                            detailFailures++;
                            System.err.printf(
                                    "collector scrape page %d item %d/%d: skipped unparsable detail %s%n",
                                    page,
                                    index + 1,
                                    pageCandidates.size(),
                                    absoluteCollectorUrl(candidate.href()));
                        }
                    } catch (RuntimeException exception) {
                        pageFailed++;
                        detailFailures++;
                        System.err.printf(
                                "collector scrape page %d item %d/%d: failed detail %s: %s%n",
                                page,
                                index + 1,
                                pageCandidates.size(),
                                absoluteCollectorUrl(candidate.href()),
                                exception.getMessage());
                    }
                    sleepBetweenDetails();
                }
            }
            if (!pageItems.isEmpty()) {
                pageInserted = batchHandler.save(pageItems);
                totalInserted += pageInserted;
                totalScraped += pageItems.size();
                soldItems.addAll(pageItems);
            }
            pagesScraped++;

            System.out.printf(
                    "collector scrape page %d complete: scraped=%d, inserted=%d, olderSkipped=%d, failed=%d, totalScraped=%d, totalInserted=%d, totalFailures=%d%n",
                    page,
                    pageAdded,
                    pageInserted,
                    pageSkippedOlder,
                    pageFailed,
                    totalScraped,
                    totalInserted,
                    detailFailures);
            if (reachedOlderItems) {
                System.out.printf("collector scrape reached min sold date %s on page %d, stopping%n", minSoldDate, page);
                break;
            }
            sleepBetweenPages();
        }
        System.out.printf(
                "collector scrape finished: pages=%d, totalScraped=%d, totalInserted=%d, totalFailures=%d%n",
                pagesScraped,
                totalScraped,
                totalInserted,
                detailFailures);
        return new ScrapeResult(pagesScraped, totalScraped, totalInserted, detailFailures);
    }

    private List<ListingCandidate> scrapePage(int page) {
        URI pageUri = pageUri(page);
        System.out.printf("collector scrape fetching page %d: %s%n", page, pageUri);
        HttpRequest request = HttpRequest.newBuilder(pageUri)
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "sv-SE,sv;q=0.9,en;q=0.8")
                .header("Cache-Control", "no-cache")
                .header("Pragma", "no-cache")
                .header("Upgrade-Insecure-Requests", "1")
                .header("User-Agent", USER_AGENT)
                .GET()
                .build();
        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException("Collector returned HTTP " + response.statusCode() + " for " + pageUri);
            }
            return parseSoldItems(response.body(), pageUri);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to fetch Collector page " + pageUri, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while fetching Collector page " + pageUri, e);
        }
    }

    private URI pageUri(int page) {
        String separator = sourceUrl.contains("?") ? "&" : "?";
        return URI.create(sourceUrl + separator + "page=" + page);
    }

    private List<ListingCandidate> parseSoldItems(String html, URI pageUri) {
        List<ListingCandidate> items = new ArrayList<>();
        Matcher matcher = LINK_PATTERN.matcher(html);
        while (matcher.find()) {
            String href = htmlDecode(matcher.group(1));
            String text = normalizeText(stripTags(matcher.group(2)));
            parseListingCandidate(href, text)
                    .ifPresent(items::add);
        }
        return items;
    }

    private Optional<ListingCandidate> parseListingCandidate(String href, String text) {
        if (!text.contains("Lägenhet") || !text.contains(" kr") || !text.contains("Stockholm")) {
            return Optional.empty();
        }

        Matcher dateMatcher = DATE_PATTERN.matcher(text);
        LocalDate soldDate = null;
        while (dateMatcher.find()) {
            soldDate = LocalDate.parse(dateMatcher.group(1));
        }
        if (soldDate == null) {
            return Optional.empty();
        }

        return Optional.of(new ListingCandidate(href, text, soldDate));
    }

    private Optional<SoldItem> scrapeDetailItem(ListingCandidate candidate, URI pageUri) {
        URI detailUri = pageUri.resolve(URI.create(absoluteCollectorUrl(candidate.href())));
        HttpRequest request = HttpRequest.newBuilder(detailUri)
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "sv-SE,sv;q=0.9,en;q=0.8")
                .header("Cache-Control", "no-cache")
                .header("Pragma", "no-cache")
                .header("Upgrade-Insecure-Requests", "1")
                .header("User-Agent", USER_AGENT)
                .GET()
                .build();
        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException("Collector returned HTTP " + response.statusCode() + " for " + detailUri);
            }
            return parseDetailItem(candidate, detailUri.toString(), response.body());
        } catch (IOException e) {
            throw new IllegalStateException("Failed to fetch Collector detail page " + detailUri, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while fetching Collector detail page " + detailUri, e);
        }
    }

    private Optional<SoldItem> parseDetailItem(ListingCandidate candidate, String sourceUrl, String html) {
        String text = normalizeText(stripTags(html));
        DetailIdentity identity = parseDetailIdentity(text)
                .orElseGet(() -> parseListingIdentity(candidate.text()).orElse(null));
        if (identity == null) {
            return Optional.empty();
        }

        Long soldPriceSek = firstLong(text, "Slutpriset blev\\s+([\\d\\s]+)\\s*kr")
                .or(() -> firstPrice(candidate.text()))
                .orElse(null);
        if (soldPriceSek == null) {
            return Optional.empty();
        }

        LocalDate soldDate = firstDate(text, "Såld eller borttagen\\s+(\\d{4}-\\d{2}-\\d{2})")
                .orElse(candidate.soldDate());

        return Optional.of(new SoldItem(
                externalId(candidate.href(), identity.address(), soldDate),
                sourceUrl,
                "Slutpris",
                identity.address(),
                identity.objectType(),
                identity.area(),
                identity.municipality(),
                soldPriceSek,
                firstLong(text, "Utropspriset var\\s+([\\d\\s]+)\\s*kr").orElse(null),
                firstSignedLong(text, "Prisutvecklingen blev\\s+([+\\-]?\\d[\\d\\s]*)\\s*kr").orElse(null),
                firstDouble(text, "Prisutvecklingen blev\\s+[+\\-]?\\d[\\d\\s]*\\s*kr\\s+\\(([+\\-]?\\d+(?:,\\d+)?)%\\)").orElse(null),
                soldDate,
                firstDouble(text, "Boarea\\s+(\\d+(?:,\\d+)?)\\s*m²").orElse(null),
                firstDouble(text, "Rum\\s+(\\d+(?:,\\d+)?)\\s*rum").orElse(null),
                firstLong(text, "Avgift\\s+([\\d\\s]+)\\s*kr/mån").orElse(null),
                firstLong(text, "Driftskostnaden är\\s+([\\d\\s]+)\\s*kr/mån").orElse(null),
                firstInteger(text, "Byggår\\s+(\\d{4})").orElse(null),
                firstDouble(text, "Den ligger på våning\\s+(\\d+(?:,\\d+)?)").orElse(null),
                firstString(text, "Lägenhetsnumret är\\s+(\\S+)").orElse(null),
                firstInteger(text, "Bostaden var till salu i\\s+(\\d+)\\s+dag").orElse(null),
                firstLong(text, "Slutpriset per kvadratmeter var\\s+([\\d\\s]+)\\s*kr/m²").orElse(null),
                firstString(text, "Den här lägenheten är en\\s+(\\S+)").orElse(null),
                parseFeatures(text),
                parseLocationPath(html)));
    }

    private String absoluteCollectorUrl(String href) {
        if (href.startsWith("http://") || href.startsWith("https://")) {
            return href;
        }
        String normalizedHref = href.startsWith("/") ? href : "/" + href;
        return URI.create("https://www.booli.se").resolve(normalizedHref).toString();
    }

    private String parseAddress(String beforePrice) {
        String withoutStatus = beforePrice.replaceFirst("^.*?\\b(?:Slutpris|Sista bud)\\s+", "");
        int typeIndex = withoutStatus.indexOf(" Lägenhet");
        if (typeIndex < 0) {
            return "";
        }
        return withoutStatus.substring(0, typeIndex).trim();
    }

    private String parseMunicipality(String beforePrice) {
        int lastDot = beforePrice.lastIndexOf('·');
        if (lastDot < 0) {
            return "";
        }
        return beforePrice.substring(lastDot + 1).trim();
    }

    private String externalId(String href, String address, LocalDate soldDate) {
        Matcher matcher = EXTERNAL_ID_PATTERN.matcher(href);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return sha256(address + "|" + soldDate + "|" + href);
    }

    private Optional<DetailIdentity> parseDetailIdentity(String text) {
        Matcher matcher = DETAIL_HEADER_PATTERN.matcher(text);
        if (!matcher.find()) {
            return Optional.empty();
        }
        return Optional.of(new DetailIdentity(
                matcher.group(1).trim(),
                matcher.group(2).trim(),
                matcher.group(3).trim(),
                matcher.group(4).trim()));
    }

    private Optional<DetailIdentity> parseListingIdentity(String text) {
        Matcher matcher = LISTING_HEADER_PATTERN.matcher(text);
        if (!matcher.find()) {
            return Optional.empty();
        }
        return Optional.of(new DetailIdentity(
                matcher.group(1).trim(),
                matcher.group(2).trim(),
                matcher.group(3).trim(),
                matcher.group(4).trim()));
    }

    private Optional<Long> firstPrice(String text) {
        Matcher matcher = PRICE_PATTERN.matcher(text);
        if (!matcher.find()) {
            return Optional.empty();
        }
        return Optional.of(parseLong(matcher.group(1)));
    }

    private Optional<Long> firstLong(String text, String pattern) {
        Matcher matcher = Pattern.compile(pattern).matcher(text);
        if (!matcher.find()) {
            return Optional.empty();
        }
        return Optional.of(parseLong(matcher.group(1)));
    }

    private Optional<Long> firstSignedLong(String text, String pattern) {
        Matcher matcher = Pattern.compile(pattern).matcher(text);
        if (!matcher.find()) {
            return Optional.empty();
        }
        String value = matcher.group(1).replaceAll("\\s", "");
        return Optional.of(Long.parseLong(value));
    }

    private Optional<Integer> firstInteger(String text, String pattern) {
        return firstLong(text, pattern).map(Long::intValue);
    }

    private Optional<Double> firstDouble(String text, String pattern) {
        Matcher matcher = Pattern.compile(pattern).matcher(text);
        if (!matcher.find()) {
            return Optional.empty();
        }
        return Optional.of(Double.parseDouble(matcher.group(1).replace(',', '.')));
    }

    private Optional<String> firstString(String text, String pattern) {
        Matcher matcher = Pattern.compile(pattern).matcher(text);
        if (!matcher.find()) {
            return Optional.empty();
        }
        return Optional.of(matcher.group(1).trim());
    }

    private Optional<LocalDate> firstDate(String text, String pattern) {
        Matcher matcher = Pattern.compile(pattern).matcher(text);
        if (!matcher.find()) {
            return Optional.empty();
        }
        return Optional.of(LocalDate.parse(matcher.group(1)));
    }

    private long parseLong(String value) {
        return Long.parseLong(value.replaceAll("[^0-9]", ""));
    }

    private List<String> parseFeatures(String text) {
        List<String> features = new ArrayList<>();
        for (String feature : List.of("Hiss", "Balkong", "Eldstad", "Uteplats")) {
            if (text.matches(".*\\b" + feature + "\\b.*")) {
                features.add(feature);
            }
        }
        return features;
    }

    private List<String> parseLocationPath(String html) {
        List<String> locationPath = new ArrayList<>();
        Matcher matcher = LINK_PATTERN.matcher(html);
        while (matcher.find()) {
            String text = normalizeText(stripTags(matcher.group(2)));
            if (text.equals("Stockholms län")
                    || text.equals("Stockholms kommun")
                    || text.equals("Kungsholmen")
                    || text.equals("Södermalm")
                    || text.equals("Östermalm")
                    || text.equals("Vasastan")
                    || text.startsWith("BRF ")
                    || text.contains("gatan")
                    || text.contains("vägen")
                    || text.contains("gränd")
                    || text.contains("strand")) {
                locationPath.add(text);
            }
        }
        return locationPath;
    }

    private String stripTags(String html) {
        return html.replaceAll("<[^>]+>", " ");
    }

    private String normalizeText(String value) {
        return Normalizer.normalize(htmlDecode(value), Normalizer.Form.NFC)
                .replace('\u00a0', ' ')
                .replaceAll("\\s+", " ")
                .trim();
    }

    private String htmlDecode(String value) {
        return value
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&nbsp;", " ");
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, 32);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    private void sleepBetweenPages() {
        sleep(pageDelay, "Collector page requests");
    }

    private void sleepBetweenDetails() {
        sleep(detailDelay, "Collector detail requests");
    }

    private void sleep(DelayRange delay, String label) {
        long delayMillis = delay.nextMillis();
        if (delayMillis <= 0) {
            return;
        }
        try {
            Thread.sleep(delayMillis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted between " + label, e);
        }
    }

    private record ListingCandidate(String href, String text, LocalDate soldDate) {
    }

    private record DetailIdentity(String address, String objectType, String area, String municipality) {
    }

    public record ScrapeResult(int pagesScraped, int totalScraped, int totalInserted, int totalFailures) {
    }

    public record DelayRange(long minMillis, long maxMillis) {
        public DelayRange {
            if (minMillis < 0 || maxMillis < 0) {
                throw new IllegalArgumentException("Delay values must be non-negative");
            }
            if (maxMillis < minMillis) {
                throw new IllegalArgumentException("Delay max must be greater than or equal to min");
            }
        }

        public long nextMillis() {
            if (minMillis == maxMillis) {
                return minMillis;
            }
            return ThreadLocalRandom.current().nextLong(minMillis, maxMillis + 1);
        }
    }

    @FunctionalInterface
    public interface SoldItemBatchHandler {
        int save(List<SoldItem> soldItems);
    }
}
