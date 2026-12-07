package in.lawsphere.desktop.api;

public record DocumentSummary(
        String id,
        String title,
        String source,
        String documentType,
        int chunkCount,
        boolean indexed,
        String indexedModel,
        String createdAt) {
}
