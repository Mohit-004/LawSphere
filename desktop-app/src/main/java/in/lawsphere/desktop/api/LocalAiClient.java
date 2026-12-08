package in.lawsphere.desktop.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.UUID;

public final class LocalAiClient {
    private static final URI DEFAULT_BASE_URI = URI.create("http://127.0.0.1:8000");

    private final URI baseUri;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public LocalAiClient() {
        this(DEFAULT_BASE_URI);
    }

    public LocalAiClient(URI baseUri) {
        this.baseUri = baseUri;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();
        this.objectMapper = new ObjectMapper()
                .setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE);
    }

    public SystemStatus getSystemStatus() {
        return get("/api/v1/system/status", SystemStatus.class);
    }

    public ModelList getModels() {
        return get("/api/v1/models", ModelList.class);
    }

    public AskResponse ask(String question, int limit) {
        return ask(question, limit, null);
    }

    public AskResponse ask(String question, int limit, String documentId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("query", question);
        payload.put("limit", limit);
        if (documentId != null && !documentId.isBlank()) {
            payload.put("document_id", documentId);
        }
        HttpRequest request = HttpRequest.newBuilder(baseUri.resolve("/api/v1/search/ask"))
                .timeout(Duration.ofMinutes(4))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(serialize(payload)))
                .build();
        try {
            HttpResponse<String> response = httpClient.send(
                    request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new AiServiceException("Local AI service returned HTTP " + response.statusCode()
                        + ": " + response.body());
            }
            return objectMapper.readValue(response.body(), AskResponse.class);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AiServiceException("Interrupted while waiting for the local answer", exception);
        } catch (IOException exception) {
            throw new AiServiceException("Could not read an answer from the local AI service", exception);
        }
    }

    public DocumentListResponse listDocuments() {
        return get("/api/v1/documents", DocumentListResponse.class);
    }

    public DocumentIngestResponse uploadDocument(Path file, String title, String source, String sourceUrl) {
        String boundary = "LawSphere-" + UUID.randomUUID();
        if (title != null && title.length() > 250) {
            throw new AiServiceException("Document titles are limited to 250 characters.");
        }
        if (source != null && source.length() > 2000) {
            throw new AiServiceException("Source references are limited to 2,000 characters.");
        }
        validateSourceUrl(sourceUrl);
        try {
            long fileSize = Files.size(file);
            if (fileSize > 20L * 1024 * 1024) {
                throw new AiServiceException("PDF, DOCX, and TXT uploads are limited to 20 MB.");
            }
            String filename = file.getFileName().toString()
                    .replace("\"", "")
                    .replace("\r", "")
                    .replace("\n", "");
            String contentType = filename.toLowerCase().endsWith(".pdf")
                    ? "application/pdf"
                    : filename.toLowerCase().endsWith(".docx")
                            ? "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                            : "text/plain; charset=UTF-8";
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            if (title != null && !title.isBlank()) {
                writeField(body, boundary, "title", title.trim());
            }
            if (source != null && !source.isBlank()) {
                writeField(body, boundary, "source", source.trim());
            }
            if (sourceUrl != null && !sourceUrl.isBlank()) {
                writeField(body, boundary, "source_url", sourceUrl.trim());
            }
            body.write(("--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n"
                    + "Content-Type: " + contentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            body.write(Files.readAllBytes(file));
            body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
            HttpRequest request = HttpRequest.newBuilder(baseUri.resolve("/api/v1/documents/upload"))
                    .timeout(Duration.ofMinutes(10))
                    .header("Accept", "application/json")
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                    .build();
            return send(request, DocumentIngestResponse.class);
        } catch (IOException exception) {
            throw new AiServiceException("Could not read the selected document", exception);
        }
    }

    public DocumentIngestResponse ingestText(String title, String source, String sourceUrl, String content) {
        if (title == null || title.isBlank()) {
            throw new AiServiceException("Enter a title for the text document.");
        }
        if (title.length() > 250) {
            throw new AiServiceException("Document titles are limited to 250 characters.");
        }
        if (source != null && source.length() > 2000) {
            throw new AiServiceException("Source references are limited to 2,000 characters.");
        }
        validateSourceUrl(sourceUrl);
        if (content == null || content.isBlank()) {
            throw new AiServiceException("Paste text content before ingesting.");
        }
        if (content.length() > 2_000_000) {
            throw new AiServiceException("Text documents are limited to 2 million characters.");
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", title.trim());
        payload.put("content", content);
        if (source != null && !source.isBlank()) {
            payload.put("source", source.trim());
        }
        if (sourceUrl != null && !sourceUrl.isBlank()) {
            payload.put("source_url", sourceUrl.trim());
        }
        HttpRequest request = HttpRequest.newBuilder(baseUri.resolve("/api/v1/documents/text"))
                .timeout(Duration.ofMinutes(2))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(serialize(payload)))
                .build();
        return send(request, DocumentIngestResponse.class);
    }

    private void validateSourceUrl(String sourceUrl) {
        if (sourceUrl == null || sourceUrl.isBlank()) {
            return;
        }
        if (sourceUrl.length() > 2048) {
            throw new AiServiceException("Source URLs are limited to 2,048 characters.");
        }
        URI uri;
        try {
            uri = URI.create(sourceUrl.trim());
        } catch (IllegalArgumentException exception) {
            throw new AiServiceException("Enter a valid HTTP or HTTPS source URL.");
        }
        if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                || uri.getHost() == null) {
            throw new AiServiceException("Enter a valid HTTP or HTTPS source URL.");
        }
    }

    public DocumentIndexResponse indexDocument(String documentId) {
        HttpRequest request = HttpRequest.newBuilder(
                        baseUri.resolve("/api/v1/documents/" + documentId + "/index"))
                .timeout(Duration.ofMinutes(10))
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        return send(request, DocumentIndexResponse.class);
    }

    public DocumentDeleteResponse deleteDocument(String documentId) {
        HttpRequest request = HttpRequest.newBuilder(
                        baseUri.resolve("/api/v1/documents/" + documentId))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json")
                .DELETE()
                .build();
        return send(request, DocumentDeleteResponse.class);
    }

    private void writeField(ByteArrayOutputStream body, String boundary, String name, String value)
            throws IOException {
        body.write(("--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n"
                + value + "\r\n").getBytes(StandardCharsets.UTF_8));
    }

    private <T> T send(HttpRequest request, Class<T> responseType) {
        try {
            HttpResponse<String> response = httpClient.send(
                    request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new AiServiceException("Local AI service returned HTTP " + response.statusCode()
                        + ": " + response.body());
            }
            return objectMapper.readValue(response.body(), responseType);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AiServiceException("Interrupted while contacting the local AI service", exception);
        } catch (IOException exception) {
            throw new AiServiceException("Could not read a response from the local AI service", exception);
        }
    }

    private String serialize(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (IOException exception) {
            throw new AiServiceException("Could not prepare a request for the local AI service", exception);
        }
    }

    private <T> T get(String path, Class<T> responseType) {
        HttpRequest request = HttpRequest.newBuilder(baseUri.resolve(path))
                .timeout(Duration.ofSeconds(4))
                .header("Accept", "application/json")
                .GET()
                .build();
        try {
            HttpResponse<String> response = httpClient.send(
                    request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new AiServiceException("Local AI service returned HTTP " + response.statusCode());
            }
            return objectMapper.readValue(response.body(), responseType);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AiServiceException("Interrupted while contacting the local AI service", exception);
        } catch (IOException exception) {
            throw new AiServiceException(
                    "Could not read a response from the local AI service at " + baseUri, exception);
        }
    }
}
