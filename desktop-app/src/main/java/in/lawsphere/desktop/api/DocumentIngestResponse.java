package in.lawsphere.desktop.api;

public record DocumentIngestResponse(
        String id,
        String title,
        String source,
        String documentType,
        int chunkCount,
        String createdAt,
        String status,
        String contentSha256) {
}
