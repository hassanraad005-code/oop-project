# How to Run the Product Detection API

## Prerequisites

### 1. Java 17
- Ensure Java 17 is installed
- Set `JAVA_HOME` environment variable to your Java installation directory
  - Example: `C:\Program Files\Java\jdk-17`
- Add Java to your PATH

### 2. Tesseract OCR (Required for OCR functionality)
- **Windows**: Download from https://github.com/UB-Mannheim/tesseract/wiki
- Install to default location: `C:\Program Files\Tesseract-OCR`
- The application will automatically detect it
- Alternatively, download tessdata from https://github.com/tesseract-ocr/tessdata and place in project root

## Running the Application

### Option 1: Using Gradle Wrapper (Recommended)

1. **Build the project:**
   ```bash
   .\gradlew.bat build
   ```

2. **Run the application:**
   ```bash
   .\gradlew.bat bootRun
   ```

### Option 2: Using Gradle Wrapper (Run without building first)
   ```bash
   .\gradlew.bat bootRun
   ```

### Option 3: Run the JAR file (after building)
   ```bash
   .\gradlew.bat build
   java -jar build\libs\ProductDetectionAPI-0.0.1-SNAPSHOT.jar
   ```

## Verify the Application is Running

Once started, you should see:
```
Started ProductDetectionApiApplication in X.XXX seconds
```

The API will be available at: **http://localhost:8080**

## Testing the API

### 1. Health Check
```bash
curl http://localhost:8080/api/products/health
```

Or open in browser: http://localhost:8080/api/products/health

### 2. Detect Product and Get Prices

**Using curl:**
```bash
curl -X POST http://localhost:8080/api/products/detect ^
  -H "Content-Type: application/json" ^
  -d "{\"imageUrl\": \"https://example.com/product-image.jpg\"}"
```

**Using PowerShell:**
```powershell
Invoke-RestMethod -Uri "http://localhost:8080/api/products/detect" `
  -Method POST `
  -ContentType "application/json" `
  -Body '{"imageUrl": "https://example.com/product-image.jpg"}'
```

**Example Request:**
```json
{
  "imageUrl": "https://example.com/product-image.jpg"
}
```

**Example Response:**
```json
{
  "productName": "Detected Product Name",
  "barcode": "1234567890123",
  "detectedText": "OCR extracted text...",
  "prices": [
    {
      "retailer": "Amazon",
      "price": 29.99,
      "currency": "USD",
      "productUrl": "https://amazon.com/product",
      "productName": "Product Name"
    }
  ],
  "bestPrice": {
    "retailer": "Amazon",
    "price": 29.99,
    "currency": "USD",
    "productUrl": "https://amazon.com/product",
    "productName": "Product Name"
  }
}
```

## Troubleshooting

### JAVA_HOME not set
1. Find your Java installation directory
2. Set environment variable:
   ```powershell
   $env:JAVA_HOME = "C:\Program Files\Java\jdk-17"
   ```
3. Or set it permanently in System Environment Variables

### Tesseract OCR not found
- Install Tesseract OCR from the link above
- Or place tessdata folder in project root directory
- The application will still run but OCR may not work

### Port 8080 already in use
- Change the port in `src/main/resources/application.properties`:
  ```
  server.port=8081
  ```

### Build fails
- Ensure you have internet connection (Gradle needs to download dependencies)
- Check Java version: `java -version` (should be 17 or higher)
- Try: `.\gradlew.bat clean build`

