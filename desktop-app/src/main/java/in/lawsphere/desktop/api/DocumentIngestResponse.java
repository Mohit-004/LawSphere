package in.lawsphere.desktop.api;

public record DocumentIngestResponse(
        String id,
        String title,
        String source,
        String sourceUrl,
        String documentType,
        int chunkCount,
        boolean indexed,
        String indexedModel,
        String createdAt,
        String status,
        String contentSha256) {
}
