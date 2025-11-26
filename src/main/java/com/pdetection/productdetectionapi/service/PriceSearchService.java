package com.pdetection.productdetectionapi.service;

import com.pdetection.productdetectionapi.dto.PriceInfo;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class PriceSearchService {

    private static final Logger logger = Logger.getLogger(PriceSearchService.class.getName());
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.124 Safari/537.36";
    private static final int TIMEOUT = 10000; // 10 seconds
    private final ExecutorService executorService;

    public PriceSearchService() {
        this.executorService = Executors.newFixedThreadPool(5);
    }

    /**
     * Searches for product prices across multiple retailers.
     * Logs each step so the flow is easy to follow in the terminal.
     */
    public List<PriceInfo> searchPrices(String productName, String barcode) {
        List<PriceInfo> allPrices = new ArrayList<>();
        List<CompletableFuture<List<PriceInfo>>> futures = new ArrayList<>();

        // Use barcode if available, otherwise use product name
        String searchQuery = (barcode != null && !barcode.isEmpty()) ? barcode : productName;

        if (searchQuery == null || searchQuery.trim().isEmpty()) {
            logger.warning("PriceSearchService: No search query available (neither product name nor barcode). " +
                    "productName=" + productName + ", barcode=" + barcode);
            return allPrices;
        }

        logger.info("PriceSearchService: Starting price search. " +
                "searchQuery=\"" + searchQuery + "\", " +
                "source=" + (barcode != null && !barcode.isEmpty() ? "BARCODE" : "PRODUCT_NAME"));

        // Search multiple retailers in parallel
        futures.add(CompletableFuture.supplyAsync(() -> searchAmazon(searchQuery), executorService));
        futures.add(CompletableFuture.supplyAsync(() -> searchGoogleShopping(searchQuery), executorService));
        futures.add(CompletableFuture.supplyAsync(() -> searchEbay(searchQuery), executorService));

        // Wait for all searches to complete
        for (CompletableFuture<List<PriceInfo>> future : futures) {
            try {
                List<PriceInfo> prices = future.get();
                allPrices.addAll(prices);
            } catch (Exception e) {
                logger.warning("PriceSearchService: Error getting search results: " + e.getMessage());
            }
        }

        logger.info("PriceSearchService: Finished price search. " +
                "totalResults=" + allPrices.size());

        return allPrices;
    }

    /**
     * Searches Amazon for product prices.
     * Logs URL and number of results found.
     */
    private List<PriceInfo> searchAmazon(String searchQuery) {
        List<PriceInfo> prices = new ArrayList<>();
        String url = null;
        try {
            url = "https://www.amazon.com/s?k=" + java.net.URLEncoder.encode(searchQuery, "UTF-8");
            logger.info("PriceSearchService/Amazon: Fetching URL: " + url);

            Document doc = Jsoup.connect(url)
                    .userAgent(USER_AGENT)
                    .timeout(TIMEOUT)
                    .get();

            Elements products = doc.select("div[data-component-type='s-search-result']");
            int count = 0;
            for (Element product : products) {
                if (count >= 5) break; // Limit to 5 results

                try {
                    Element titleElement = product.selectFirst("h2 a span");
                    Element priceElement = product.selectFirst("span.a-price-whole");
                    Element linkElement = product.selectFirst("h2 a");

                    if (titleElement != null && priceElement != null) {
                        String title = titleElement.text();
                        String priceText = priceElement.text().replace(",", "");
                        String productUrl = linkElement != null ?
                                "https://www.amazon.com" + linkElement.attr("href") : null;

                        BigDecimal price = parsePrice(priceText);
                        if (price != null) {
                            prices.add(new PriceInfo("Amazon", price, "USD", productUrl, title));
                            count++;
                        }
                    }
                } catch (Exception e) {
                    logger.fine("PriceSearchService/Amazon: Error parsing product: " + e.getMessage());
                }
            }

            logger.info("PriceSearchService/Amazon: Found " + prices.size() +
                    " results for query \"" + searchQuery + "\"");
        } catch (Exception e) {
            logger.warning("PriceSearchService/Amazon: Search failed for URL " + url +
                    " - " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        return prices;
    }

    /**
     * Searches Google Shopping for product prices.
     * Logs URL and number of results found.
     */
    private List<PriceInfo> searchGoogleShopping(String searchQuery) {
        List<PriceInfo> prices = new ArrayList<>();
        String url = null;
        try {
            url = "https://www.google.com/search?tbm=shop&q=" +
                    java.net.URLEncoder.encode(searchQuery, "UTF-8");
            logger.info("PriceSearchService/GoogleShopping: Fetching URL: " + url);

            Document doc = Jsoup.connect(url)
                    .userAgent(USER_AGENT)
                    .timeout(TIMEOUT)
                    .get();

            Elements products = doc.select("div[data-docid]");
            int count = 0;
            for (Element product : products) {
                if (count >= 5) break; // Limit to 5 results

                try {
                    Element titleElement = product.selectFirst("h3");
                    Element priceElement = product.selectFirst("span[aria-label*='$'], span:containsOwn($)");
                    Element linkElement = product.selectFirst("a");

                    if (titleElement != null) {
                        String title = titleElement.text();
                        String priceText = "";

                        // Try multiple selectors for price
                        if (priceElement == null) {
                            priceElement = product.selectFirst("span:contains($)");
                        }
                        if (priceElement != null) {
                            priceText = priceElement.text();
                        }

                        String productUrl = linkElement != null ? linkElement.attr("href") : null;
                        if (productUrl != null && productUrl.startsWith("/url?q=")) {
                            productUrl = productUrl.substring(7);
                            int ampIndex = productUrl.indexOf("&");
                            if (ampIndex > 0) {
                                productUrl = productUrl.substring(0, ampIndex);
                            }
                        }

                        BigDecimal price = parsePrice(priceText);
                        if (price != null) {
                            String retailer = extractRetailer(product);
                            prices.add(new PriceInfo(retailer != null ? retailer : "Google Shopping",
                                    price, "USD", productUrl, title));
                            count++;
                        }
                    }
                } catch (Exception e) {
                    logger.fine("PriceSearchService/GoogleShopping: Error parsing product: " + e.getMessage());
                }
            }

            logger.info("PriceSearchService/GoogleShopping: Found " + prices.size() +
                    " results for query \"" + searchQuery + "\"");
        } catch (Exception e) {
            logger.warning("PriceSearchService/GoogleShopping: Search failed for URL " + url +
                    " - " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        return prices;
    }

    /**
     * Searches eBay for product prices.
     * Logs URL and number of results found.
     */
    private List<PriceInfo> searchEbay(String searchQuery) {
        List<PriceInfo> prices = new ArrayList<>();
        String url = null;
        try {
            url = "https://www.ebay.com/sch/i.html?_nkw=" +
                    java.net.URLEncoder.encode(searchQuery, "UTF-8");
            logger.info("PriceSearchService/eBay: Fetching URL: " + url);

            Document doc = Jsoup.connect(url)
                    .userAgent(USER_AGENT)
                    .timeout(TIMEOUT)
                    .get();

            Elements products = doc.select("li.s-item");
            int count = 0;
            for (Element product : products) {
                if (count >= 5) break; // Limit to 5 results

                try {
                    Element titleElement = product.selectFirst("h3.s-item__title");
                    Element priceElement = product.selectFirst("span.s-item__price");
                    Element linkElement = product.selectFirst("a.s-item__link");

                    if (titleElement != null && priceElement != null) {
                        String title = titleElement.text();
                        String priceText = priceElement.text();
                        String productUrl = linkElement != null ? linkElement.attr("href") : null;

                        BigDecimal price = parsePrice(priceText);
                        if (price != null) {
                            prices.add(new PriceInfo("eBay", price, "USD", productUrl, title));
                            count++;
                        }
                    }
                } catch (Exception e) {
                    logger.fine("PriceSearchService/eBay: Error parsing product: " + e.getMessage());
                }
            }

            logger.info("PriceSearchService/eBay: Found " + prices.size() +
                    " results for query \"" + searchQuery + "\"");
        } catch (Exception e) {
            logger.warning("PriceSearchService/eBay: Search failed for URL " + url +
                    " - " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        return prices;
    }

    /**
     * Extracts retailer name from Google Shopping result
     */
    private String extractRetailer(Element product) {
        try {
            Element retailerElement = product.selectFirst("span[aria-label*='from'], .sh-osd__seller-name");
            if (retailerElement != null) {
                return retailerElement.text();
            }
        } catch (Exception e) {
            // Ignore
        }
        return null;
    }

    /**
     * Parses price from text string
     */
    private BigDecimal parsePrice(String priceText) {
        if (priceText == null || priceText.trim().isEmpty()) {
            return null;
        }

        // Pattern to match price: $XX.XX or XX.XX
        Pattern pattern = Pattern.compile("\\$?([\\d,]+(?:\\.\\d{2})?)");
        Matcher matcher = pattern.matcher(priceText.replace(",", ""));

        if (matcher.find()) {
            try {
                String priceStr = matcher.group(1).replace(",", "");
                return new BigDecimal(priceStr).setScale(2, RoundingMode.HALF_UP);
            } catch (NumberFormatException e) {
                logger.fine("Failed to parse price: " + priceText);
            }
        }

        return null;
    }

    /**
     * Finds the best (lowest) price from a list of prices
     */
    public PriceInfo findBestPrice(List<PriceInfo> prices) {
        if (prices == null || prices.isEmpty()) {
            return null;
        }

        return prices.stream()
                .filter(p -> p.getPrice() != null)
                .min(Comparator.comparing(PriceInfo::getPrice))
                .orElse(null);
    }
}

