package ru.crpt;

import com.google.gson.Gson;

import java.io.*;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public class CrptApi {

    private static final String API_URL = "https://ismp.crpt.ru/api/v3";

    public static void main(String[] args) {
        CrptApi api = new CrptApi(3, 1, TimeUnit.SECONDS);

        AuthorizationKey key = api.getAuthorizationKey();
        Scanner scanner = new Scanner(System.in);
        System.out.println("Your key data is: " + key.getData());
        System.out.println("You should sign the data by CryptoPro here: https://www.cryptopro.ru/sites/default/files/products/cades/demopage/cades_bes_sample.html");
        System.out.println("Enter signed data:");
        String base64 = scanner.nextLine();
        key.setData(base64);
        String token = api.getToken(key);

        final String inn = "1234567890";
        Document document = new Document();
        document.setDocId("");
        document.setDocStatus("NEW");
        document.setDocType("INCOMING");
        document.setParticipantInn(inn);
        document.setProductionDate("2023-08-01");
        document.setProducerInn(inn);
        document.setOwnerInn(inn);
        document.setProductionType(Document.ProductionType.OWN_PRODUCTION);
        document.setRegDate("2023-08-01");

        document.addProduct(new Product(inn, inn, document.production_date, "2105009100"));
        document.addProduct(new Product(inn, inn, document.production_date, "2105009120"));

        api.createDocument(document, token);

        api.limiter.shutdown();
    }

    private final RateLimiter limiter;

    public CrptApi(int requestLimit, long period, TimeUnit unit)  {
        limiter = new RateLimiter(requestLimit, period, unit);
    }

    public void createDocument(Document document, String token) {
        try {
            String productGroup = "milk";
            String certificate = "JEOPMSXVWKQIFHKDNICFCGFPKTNZPJ";
            String response = sendRequest(
                    new RequestData("POST", "/lk/documents/create", "application/json;charset=UTF-8")
                            .setToken(token)
                            .setParameters("pg=" + productGroup)
                            .setBinaryData(new DocumentDTO(document, productGroup, certificate)));
            System.out.println(response);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public AuthorizationKey getAuthorizationKey() {
        try {
            String response = sendRequest(new RequestData("GET", "/auth/cert/key", "application/json;charset=UTF-8"));
            return new Gson().fromJson(response, AuthorizationKey.class);
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    public String getToken(AuthorizationKey key) {
        if (key != null) {
            try {
                String response = sendRequest(new RequestData("POST", "/auth/cert/", "application/json;charset=UTF-8")
                    .setBinaryData(key));
                TokenResponse tokenResponse = new Gson().fromJson(response, TokenResponse.class);
                return tokenResponse.token;
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        return null;
    }

    private String sendRequest(RequestData requestData) throws IOException, InterruptedException {
        limiter.acquire();

        HttpURLConnection connection = (HttpURLConnection) new URL(API_URL + requestData.getEndPoint() + requestData.getParams()).openConnection();
        connection.setRequestMethod(requestData.getRequestMethod());
        connection.setRequestProperty("Content-Type", requestData.getContentType());
        String token = requestData.getToken();
        if (token != null && !token.isEmpty()) {
            connection.setRequestProperty("Authorization", "Bearer " + token);
        }

        String binaryData = requestData.getBinaryData();
        if (binaryData != null && !binaryData.isEmpty()) {
            connection.setDoOutput(true);

            try (OutputStream os = connection.getOutputStream()) {
                byte[] input = binaryData.getBytes(StandardCharsets.UTF_8);
                os.write(input, 0, input.length);
            }
        }

        StringBuilder response = handleResponse(connection);
        return response.toString();
    }

    private StringBuilder handleResponse(HttpURLConnection connection) throws IOException {
        try {
            int responseCode = connection.getResponseCode();
            StringBuilder response = new StringBuilder();
            if (responseCode == HttpURLConnection.HTTP_OK) {
                try (BufferedReader in = new BufferedReader(new InputStreamReader(connection.getInputStream()))) {
                    String inputLine;
                    while ((inputLine = in.readLine()) != null) {
                        response.append(inputLine);
                    }
                } catch (Exception e) {
                    throw new ConnectException("Response read failed with exception: " + e);
                }
                return response;
            } else {
                try (BufferedReader errorReader = new BufferedReader(new InputStreamReader(connection.getErrorStream(), "utf-8"))) {
                    String responseLine;
                    while ((responseLine = errorReader.readLine()) != null) {
                        response.append(responseLine.trim());
                    }
                }
                return response;
            }
        } finally {
            connection.disconnect();
        }
    }

    private static class DocumentDTO {
        public enum DocumentType {
            LP_INTRODUCE_GOODS,
            LP_INTRODUCE_GOODS_CSV,
            LP_INTRODUCE_GOODS_XML
        }

        private String product_document;
        private String product_group;
        private String signature;

        private DocumentType type = DocumentType.LP_INTRODUCE_GOODS;
        private String document_format = "MANUAL";

        public DocumentDTO(Document document, String product_group, String signature) {
            this.product_document = Base64.getEncoder().encodeToString(new Gson().toJson(document).getBytes());
            this.product_group = product_group;
            this.signature = signature;
        }
    }

    public static class Document {
        enum ProductionType {
            OWN_PRODUCTION,
            CONTRACT_PRODUCTION
        }

        private String doc_id;
        private String doc_status;
        private String doc_type;
        private boolean importRequest;
        private String owner_inn;
        private String participant_inn;
        private String producer_inn;
        private String production_date;
        private ProductionType production_type;
        private List<Product> products;
        private String reg_date;
        private String reg_number;

        public void addProduct(Product product) {
            if (products == null) {
                products = new ArrayList<>();
            }
            products.add(product);
        }

        public String getDoc_id() {
            return doc_id;
        }

        public void setDocId(String doc_id) {
            this.doc_id = doc_id;
        }

        public String getDoc_status() {
            return doc_status;
        }

        public void setDocStatus(String doc_status) {
            this.doc_status = doc_status;
        }

        public String getDoc_type() {
            return doc_type;
        }

        public void setDocType(String doc_type) {
            this.doc_type = doc_type;
        }

        public boolean isImportRequest() {
            return importRequest;
        }

        public void setImportRequest(boolean importRequest) {
            this.importRequest = importRequest;
        }

        public String getOwner_inn() {
            return owner_inn;
        }

        public void setOwnerInn(String owner_inn) {
            this.owner_inn = owner_inn;
        }

        public String getParticipant_inn() {
            return participant_inn;
        }

        public void setParticipantInn(String participant_inn) {
            this.participant_inn = participant_inn;
        }

        public String getProducer_inn() {
            return producer_inn;
        }

        public void setProducerInn(String producer_inn) {
            this.producer_inn = producer_inn;
        }

        public String getProduction_date() {
            return production_date;
        }

        public void setProductionDate(String production_date) {
            this.production_date = production_date;
        }

        public ProductionType getProduction_type() {
            return production_type;
        }

        public void setProductionType(ProductionType production_type) {
            this.production_type = production_type;
        }

        public List<Product> getProducts() {
            return products;
        }

        public void setProducts(List<Product> products) {
            this.products = products;
        }

        public String getReg_date() {
            return reg_date;
        }

        public void setRegDate(String reg_date) {
            this.reg_date = reg_date;
        }

        public String getReg_number() {
            return reg_number;
        }

        public void setReg_number(String reg_number) {
            this.reg_number = reg_number;
        }
    }

    public static class Product {
        public enum CertificateDocument {
            CONFORMITY_CERTIFICATE,
            CONFORMITY_DECLARATION
        }

        private CertificateDocument certificate_document;
        private String certificate_document_date;
        private String certificate_document_number;
        private final String owner_inn;
        private final String producer_inn;
        private final String production_date;

        private final String tnved_code;
        private String uit_code;
        private String uitu_code;

        public Product(String owner_inn, String producer_inn, String production_date, String tnved_code) {
            this.owner_inn = owner_inn;
            this.producer_inn = producer_inn;
            this.production_date = production_date;
            this.tnved_code = tnved_code;
            this.uitu_code = tnved_code;
        }

        public CertificateDocument getCertificate_document() {
            return certificate_document;
        }

        public void setCertificate_document(CertificateDocument certificate_document) {
            this.certificate_document = certificate_document;
        }

        public String getCertificate_document_date() {
            return certificate_document_date;
        }

        public void setCertificate_document_date(String certificate_document_date) {
            this.certificate_document_date = certificate_document_date;
        }

        public String getCertificate_document_number() {
            return certificate_document_number;
        }

        public void setCertificate_document_number(String certificate_document_number) {
            this.certificate_document_number = certificate_document_number;
        }

        public String getOwner_inn() {
            return owner_inn;
        }

        public String getProducer_inn() {
            return producer_inn;
        }

        public String getProduction_date() {
            return production_date;
        }

        public String getTnved_code() {
            return tnved_code;
        }

        public String getUit_code() {
            return uit_code;
        }

        public void setUit_code(String uit_code) {
            this.uit_code = uit_code;
        }

        public String getUitu_code() {
            return uitu_code;
        }

        public void setUitu_code(String uitu_code) {
            this.uitu_code = uitu_code;
        }
    }

    public static class RateLimiter {

        private final int maxRequestsPerPeriod;
        private final long periodInMillis;
        private final Semaphore semaphore;
        private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(1);
        private ScheduledFuture<?> resetTask;
        private long lastResetTime;


        public RateLimiter(int maxRequestsPerPeriod, long period, TimeUnit unit) {
            this.maxRequestsPerPeriod = maxRequestsPerPeriod;
            this.periodInMillis = unit.toMillis(period);
            this.semaphore = new Semaphore(maxRequestsPerPeriod, true);
            this.lastResetTime = System.currentTimeMillis();

            scheduleReset();
        }

        public void scheduleReset() {
            synchronized (this) {
                if (resetTask != null) {
                    resetTask.cancel(false);
                }

                long delay = Math.max(0, periodInMillis - (System.currentTimeMillis() - lastResetTime));
                resetTask = scheduler.schedule(() -> {
                    semaphore.release(maxRequestsPerPeriod - semaphore.availablePermits());
                    synchronized (RateLimiter.this) {
                        lastResetTime = System.currentTimeMillis();
                    }
                    scheduleReset();
                }, delay, TimeUnit.MILLISECONDS);
            }
        }

        public void acquire() throws InterruptedException {
            semaphore.acquire();
        }

        public void shutdown() {
            scheduler.shutdown();
            try {
                if (!scheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                    scheduler.shutdownNow();
                }
            } catch (InterruptedException e) {
                scheduler.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
    }

    private static class RequestData {
        private final String endPoint;
        private final String contentType;
        private final String requestMethod;
        private String binaryData;
        private String token;
        private String[] params;

        public RequestData(String requestMethod, String endPoint, String contentType) {
            this.endPoint = endPoint;
            this.contentType = contentType;
            this.requestMethod = requestMethod;
        }

        public RequestData setParameters(String... parameters) {
            this.params = parameters;
            return this;
        }

        public RequestData setToken(String token) {
            this.token = token;
            return this;
        }

        public RequestData setBinaryData(Object data) {
            binaryData = new Gson().toJson(data);
            return this;
        }

        public String getBinaryData() {
            return binaryData;
        }

        public String getToken() {
            return token;
        }

        public String getParams() {
            if (params != null) {
                StringJoiner joiner = new StringJoiner("&");
                for (String param : params) {
                    joiner.add(param);
                }
                if (joiner.length() > 0) {
                    return "?" + joiner;
                }
            }
            return "";
        }

        public String getEndPoint() {
            return endPoint;
        }

        public String getContentType() {
            return contentType;
        }

        public String getRequestMethod() {
            return requestMethod;
        }
    }

    public static class AuthorizationKey {
        String uuid;
        String data;

        public String getUuid() {
            return uuid;
        }

        public String getData() {
            return data;
        }

        public void setData(String data) {
            this.data = data;
        }
    }

    public static class TokenResponse {
        String token;
        String code;
        String error_message;
        String description;

        @Override
        public String toString() {
            return "TokenResponse{" +
                    "token='" + token + '\'' +
                    ", code='" + code + '\'' +
                    ", error_message='" + error_message + '\'' +
                    ", description='" + description + '\'' +
                    '}';
        }
    }

}
