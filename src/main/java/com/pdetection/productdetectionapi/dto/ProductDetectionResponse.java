package com.pdetection.productdetectionapi.dto;

import java.math.BigDecimal;
import java.util.List;

public class ProductDetectionResponse {
    private String productName;
    private String barcode;
    private List<PriceInfo> prices;
    private PriceInfo bestPrice;
    private String detectedText;

    public ProductDetectionResponse() {
    }

    public ProductDetectionResponse(String productName, String barcode, List<PriceInfo> prices, PriceInfo bestPrice, String detectedText) {
        this.productName = productName;
        this.barcode = barcode;
        this.prices = prices;
        this.bestPrice = bestPrice;
        this.detectedText = detectedText;
    }

    public String getProductName() {
        return productName;
    }

    public void setProductName(String productName) {
        this.productName = productName;
    }

    public String getBarcode() {
        return barcode;
    }

    public void setBarcode(String barcode) {
        this.barcode = barcode;
    }

    public List<PriceInfo> getPrices() {
        return prices;
    }

    public void setPrices(List<PriceInfo> prices) {
        this.prices = prices;
    }

    public PriceInfo getBestPrice() {
        return bestPrice;
    }

    public void setBestPrice(PriceInfo bestPrice) {
        this.bestPrice = bestPrice;
    }

    public String getDetectedText() {
        return detectedText;
    }

    public void setDetectedText(String detectedText) {
        this.detectedText = detectedText;
    }
}

