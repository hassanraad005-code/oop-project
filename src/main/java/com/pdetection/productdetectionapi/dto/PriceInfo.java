package com.pdetection.productdetectionapi.dto;

import java.math.BigDecimal;

public class PriceInfo {
    private String retailer;
    private BigDecimal price;
    private String currency;
    private String productUrl;
    private String productName;

    public PriceInfo() {
    }

    public PriceInfo(String retailer, BigDecimal price, String currency, String productUrl, String productName) {
        this.retailer = retailer;
        this.price = price;
        this.currency = currency;
        this.productUrl = productUrl;
        this.productName = productName;
    }

    public String getRetailer() {
        return retailer;
    }

    public void setRetailer(String retailer) {
        this.retailer = retailer;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public void setPrice(BigDecimal price) {
        this.price = price;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public String getProductUrl() {
        return productUrl;
    }

    public void setProductUrl(String productUrl) {
        this.productUrl = productUrl;
    }

    public String getProductName() {
        return productName;
    }

    public void setProductName(String productName) {
        this.productName = productName;
    }
}

