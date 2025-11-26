package com.pdetection.productdetectionapi.controller;

import com.pdetection.productdetectionapi.dto.PriceInfo;
import com.pdetection.productdetectionapi.dto.ProductDetectionRequest;
import com.pdetection.productdetectionapi.dto.ProductDetectionResponse;
import com.pdetection.productdetectionapi.service.ImageProcessingService;
import com.pdetection.productdetectionapi.service.PriceSearchService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/products")
@CrossOrigin(origins = "*")
public class ProductDetectionController {

    private final ImageProcessingService imageProcessingService;
    private final PriceSearchService priceSearchService;

    public ProductDetectionController(ImageProcessingService imageProcessingService,
                                     PriceSearchService priceSearchService) {
        this.imageProcessingService = imageProcessingService;
        this.priceSearchService = priceSearchService;
    }

    @PostMapping("/detect")
    public ResponseEntity<ProductDetectionResponse> detectProduct(@Valid @RequestBody ProductDetectionRequest request) {
        try {
            // Step 1: Process image (OCR and barcode detection)
            ImageProcessingService.ImageProcessingResult processingResult = 
                imageProcessingService.processImage(request.getImageUrl());

            // Step 2: Search for prices using detected product name or barcode
            List<PriceInfo> prices = priceSearchService.searchPrices(
                processingResult.getProductName(),
                processingResult.getBarcode()
            );

            // Step 3: Find the best price
            PriceInfo bestPrice = priceSearchService.findBestPrice(prices);

            // Step 4: If we have a barcode but no product name, try to get it from search results
            String productName = processingResult.getProductName();
            if ((productName == null || productName.isEmpty()) && 
                !prices.isEmpty() && 
                prices.get(0).getProductName() != null) {
                // Use product name from first search result
                productName = prices.get(0).getProductName();
            }

            // Step 5: Build response
            ProductDetectionResponse response = new ProductDetectionResponse(
                productName,
                processingResult.getBarcode(),
                prices,
                bestPrice,
                processingResult.getOcrText()
            );

            return ResponseEntity.ok(response);
        } catch (Exception e) {
            // Return error response
            ProductDetectionResponse errorResponse = new ProductDetectionResponse();
            errorResponse.setProductName("Error processing image");
            errorResponse.setDetectedText("Error: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
        }
    }

    @GetMapping("/health")
    public ResponseEntity<String> health() {
        return ResponseEntity.ok("Product Detection API is running");
    }
}

