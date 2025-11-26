package com.pdetection.productdetectionapi.service;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.Result;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import net.sourceforge.tess4j.Tesseract;
import net.sourceforge.tess4j.TesseractException;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.logging.Logger;

@Service
public class ImageProcessingService {

    private static final Logger logger = Logger.getLogger(ImageProcessingService.class.getName());
    private final Tesseract tesseract;
    private final WebClient webClient;

    public ImageProcessingService() {
        this.tesseract = new Tesseract();
        try {
            // Try to set tessdata path - Tesseract will use default if this fails
            String tessdataPath = System.getProperty("user.dir") + "/tessdata";
            java.io.File tessdataDir = new java.io.File(tessdataPath);
            if (tessdataDir.exists() && tessdataDir.isDirectory()) {
                tesseract.setDatapath(tessdataPath);
                logger.info("Using tessdata path: " + tessdataPath);
            } else {
                // Try system default locations
                String os = System.getProperty("os.name").toLowerCase();
                String defaultPath = null;
                if (os.contains("win")) {
                    // Windows default location - try multiple common paths
                    String[] winPaths = {
                        "C:/Program Files/Tesseract-OCR/tessdata",
                        "C:/Program Files (x86)/Tesseract-OCR/tessdata",
                        System.getenv("TESSDATA_PREFIX") != null ? System.getenv("TESSDATA_PREFIX") + "/tessdata" : null
                    };
                    for (String path : winPaths) {
                        if (path != null && new java.io.File(path).exists()) {
                            defaultPath = path;
                            break;
                        }
                    }
                } else if (os.contains("mac")) {
                    // macOS default location
                    defaultPath = "/usr/local/share/tessdata";
                } else {
                    // Linux default location
                    defaultPath = "/usr/share/tesseract-ocr/5/tessdata";
                }
                
                if (defaultPath != null && new java.io.File(defaultPath).exists()) {
                    tesseract.setDatapath(defaultPath);
                    logger.info("Using tessdata path: " + defaultPath);
                } else {
                    logger.warning("Could not find tessdata directory. Tesseract will try to use default system path.");
                }
            }
        } catch (Exception e) {
            logger.warning("Could not set custom tessdata path, Tesseract will use default: " + e.getMessage());
        }
        
        try {
            tesseract.setLanguage("eng");
            logger.info("Tesseract initialized with language: eng");
        } catch (Exception e) {
            logger.warning("Could not set Tesseract language: " + e.getMessage());
        }
        
        this.webClient = WebClient.builder()
                .defaultHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                .codecs(configurer -> configurer.defaultCodecs().maxInMemorySize(10 * 1024 * 1024)) // 10MB buffer for large images
                .build();
    }

    /**
     * Downloads an image from a URL and returns it as a BufferedImage
     */
    public BufferedImage downloadImage(String imageUrl) throws IOException {
        try {
            logger.info("Attempting to download image from URL: " + imageUrl);
            
            byte[] imageBytes = webClient.get()
                    .uri(imageUrl)
                    .retrieve()
                    .onStatus(status -> status.is4xxClientError() || status.is5xxServerError(), 
                            response -> {
                                logger.severe("HTTP error downloading image: " + response.statusCode() + 
                                        " from URL: " + imageUrl);
                                return Mono.error(new WebClientResponseException(
                                        response.statusCode().value(),
                                        "HTTP " + response.statusCode() + " error downloading image",
                                        response.headers().asHttpHeaders(),
                                        null,
                                        null));
                            })
                    .bodyToMono(byte[].class)
                    .timeout(Duration.ofSeconds(60))
                    .retryWhen(Retry.backoff(2, Duration.ofSeconds(2))
                            .filter(throwable -> {
                                if (throwable instanceof WebClientResponseException) {
                                    WebClientResponseException ex = (WebClientResponseException) throwable;
                                    // Only retry on 5xx server errors
                                    return ex.getStatusCode().is5xxServerError();
                                }
                                // Retry on network/timeout errors
                                return throwable instanceof java.util.concurrent.TimeoutException ||
                                       throwable instanceof java.net.SocketTimeoutException;
                            }))
                    .onErrorResume(WebClientResponseException.class, ex -> {
                        logger.severe("HTTP error downloading image: " + ex.getStatusCode() + 
                                " - " + ex.getMessage() + " from URL: " + imageUrl);
                        return Mono.error(new IOException("Failed to download image: HTTP " + 
                                ex.getStatusCode() + " - " + ex.getMessage(), ex));
                    })
                    .onErrorResume(Exception.class, ex -> {
                        logger.severe("Error downloading image from URL: " + imageUrl + 
                                " - " + ex.getClass().getSimpleName() + ": " + ex.getMessage());
                        if (ex.getCause() != null) {
                            logger.severe("Caused by: " + ex.getCause().getClass().getSimpleName() + 
                                    ": " + ex.getCause().getMessage());
                        }
                        return Mono.error(new IOException("Failed to download image from URL: " + 
                                imageUrl + " - " + ex.getMessage(), ex));
                    })
                    .block();

            if (imageBytes == null || imageBytes.length == 0) {
                throw new IOException("Failed to download image from URL: " + imageUrl + " - Empty response");
            }

            logger.info("Successfully downloaded " + imageBytes.length + " bytes from URL: " + imageUrl);

            try (InputStream inputStream = new ByteArrayInputStream(imageBytes)) {
                BufferedImage image = ImageIO.read(inputStream);
                if (image == null) {
                    throw new IOException("Failed to parse image from URL: " + imageUrl + " - Invalid image format");
                }
                logger.info("Successfully parsed image: " + image.getWidth() + "x" + image.getHeight());
                return image;
            }
        } catch (RuntimeException e) {
            // Unwrap the actual exception if it's wrapped
            Throwable cause = e.getCause();
            if (cause instanceof IOException) {
                throw (IOException) cause;
            }
            logger.severe("Runtime exception downloading image: " + e.getClass().getSimpleName() + 
                    " - " + e.getMessage());
            throw new IOException("Failed to download image from URL: " + imageUrl, e);
        }
    }

    /**
     * Preprocesses image for better OCR results
     * Converts to RGB format, ensures proper image type, and resizes if too large
     */
    private BufferedImage preprocessImageForOCR(BufferedImage originalImage) {
        if (originalImage == null) {
            throw new IllegalArgumentException("Image cannot be null");
        }
        
        int width = originalImage.getWidth();
        int height = originalImage.getHeight();
        
        // Resize if image is too large (to prevent memory issues)
        // Tesseract works well with images up to 3000px on the longest side
        int maxDimension = 3000;
        if (width > maxDimension || height > maxDimension) {
            double scale = Math.min((double) maxDimension / width, (double) maxDimension / height);
            int newWidth = (int) (width * scale);
            int newHeight = (int) (height * scale);
            logger.info("Resizing image from " + width + "x" + height + " to " + newWidth + "x" + newHeight);
            
            BufferedImage resized = new BufferedImage(newWidth, newHeight, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = resized.createGraphics();
            try {
                g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, 
                        java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(originalImage, 0, 0, newWidth, newHeight, null);
            } finally {
                g.dispose();
            }
            originalImage = resized;
            width = newWidth;
            height = newHeight;
        }
        
        // Check if image is already in the correct format
        if (originalImage.getType() == BufferedImage.TYPE_INT_RGB) {
            return originalImage;
        }
        
        // Create a new RGB image
        BufferedImage rgbImage = new BufferedImage(
                width,
                height,
                BufferedImage.TYPE_INT_RGB
        );
        
        // Draw the original image onto the new RGB image
        Graphics2D g = rgbImage.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, width, height);
            g.drawImage(originalImage, 0, 0, null);
        } finally {
            g.dispose();
        }
        
        return rgbImage;
    }

    /**
     * Performs OCR on an image to extract text
     */
    public String performOCR(BufferedImage image) {
        if (image == null) {
            logger.warning("OCR failed: Image is null");
            return "";
        }
        
        try {
            logger.info("Starting OCR on image: " + image.getWidth() + "x" + image.getHeight() + 
                    ", type: " + image.getType());
            
            // Preprocess image to ensure it's in the correct format for Tesseract
            BufferedImage processedImage = preprocessImageForOCR(image);
            
            // Set OCR configuration for better results
            tesseract.setPageSegMode(1); // Automatic page segmentation with OSD
            tesseract.setOcrEngineMode(1); // Neural nets LSTM engine only
            
            // Perform OCR
            String result = tesseract.doOCR(processedImage);
            
            if (result != null) {
                String trimmed = result.trim();
                logger.info("OCR completed successfully. Extracted " + trimmed.length() + " characters");
                return trimmed;
            } else {
                logger.warning("OCR returned null result");
                return "";
            }
        } catch (TesseractException e) {
            logger.warning("TesseractException during OCR: " + e.getMessage());
            if (e.getCause() != null) {
                logger.warning("Caused by: " + e.getCause().getClass().getSimpleName() + 
                        " - " + e.getCause().getMessage());
            }
            return "";
        } catch (Error e) {
            // Catch native library errors like "Invalid memory access"
            logger.severe("Native library error during OCR: " + e.getClass().getSimpleName() + 
                    " - " + e.getMessage());
            if (e.getCause() != null) {
                logger.severe("Caused by: " + e.getCause().getClass().getSimpleName() + 
                        " - " + e.getCause().getMessage());
            }
            return "";
        } catch (Exception e) {
            // Catch any other exceptions including InvocationTargetException
            logger.severe("Unexpected error during OCR: " + e.getClass().getSimpleName() + 
                    " - " + e.getMessage());
            if (e.getCause() != null) {
                logger.severe("Caused by: " + e.getCause().getClass().getSimpleName() + 
                        " - " + e.getCause().getMessage());
            }
            // Check if it's an InvocationTargetException wrapping an Error
            if (e instanceof java.lang.reflect.InvocationTargetException) {
                Throwable targetException = ((java.lang.reflect.InvocationTargetException) e).getTargetException();
                if (targetException instanceof Error) {
                    logger.severe("Wrapped Error: " + targetException.getClass().getSimpleName() + 
                            " - " + targetException.getMessage());
                }
            }
            return "";
        }
    }

    /**
     * Detects barcode in an image
     */
    public String detectBarcode(BufferedImage image) {
        try {
            BinaryBitmap binaryBitmap = new BinaryBitmap(
                    new HybridBinarizer(new BufferedImageLuminanceSource(image))
            );
            Result result = new MultiFormatReader().decode(binaryBitmap);
            return result != null ? result.getText() : null;
        } catch (Exception e) {
            logger.info("No barcode detected or barcode detection failed: " + e.getMessage());
            return null;
        }
    }

    /**
     * Processes an image URL: downloads, detects barcode, and performs OCR if needed
     * Strategy: If barcode is found, skip OCR (barcode images don't contain readable product names).
     *           If no barcode, use OCR to extract product name from text.
     */
    public ImageProcessingResult processImage(String imageUrl) {
        try {
            BufferedImage image = downloadImage(imageUrl);
            
            // Step 1: Try barcode detection first (more reliable)
            String barcode = detectBarcode(image);
            String ocrText = "";
            String productName = null;
            
            if (barcode != null && !barcode.isEmpty()) {
                // Barcode found - skip OCR since barcode images typically don't have readable product names
                logger.info("Barcode detected: " + barcode + ". Skipping OCR.");
            } else {
                // No barcode found - use OCR to extract product name from text
                logger.info("No barcode detected. Attempting OCR to extract product name.");
                ocrText = performOCR(image);
                productName = extractProductName(ocrText);
                
                if (productName != null && !productName.isEmpty()) {
                    logger.info("Product name extracted from OCR: " + productName);
                } else {
                    logger.info("No product name could be extracted from OCR text.");
                }
            }
            
            return new ImageProcessingResult(productName, barcode, ocrText);
        } catch (Exception e) {
            logger.severe("Error processing image: " + e.getMessage());
            if (e.getCause() != null) {
                logger.severe("Caused by: " + e.getCause().getClass().getSimpleName() + 
                        " - " + e.getCause().getMessage());
            }
            return new ImageProcessingResult(null, null, "");
        }
    }

    /**
     * Extracts product name from OCR text
     * Simple implementation - takes the first non-empty line
     */
    private String extractProductName(String ocrText) {
        if (ocrText == null || ocrText.trim().isEmpty()) {
            return null;
        }
        
        String[] lines = ocrText.split("\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty() && trimmed.length() > 3) {
                return trimmed;
            }
        }
        
        return ocrText.trim().substring(0, Math.min(100, ocrText.trim().length()));
    }

    /**
     * Result class for image processing
     */
    public static class ImageProcessingResult {
        private final String productName;
        private final String barcode;
        private final String ocrText;

        public ImageProcessingResult(String productName, String barcode, String ocrText) {
            this.productName = productName;
            this.barcode = barcode;
            this.ocrText = ocrText;
        }

        public String getProductName() {
            return productName;
        }

        public String getBarcode() {
            return barcode;
        }

        public String getOcrText() {
            return ocrText;
        }
    }
}

