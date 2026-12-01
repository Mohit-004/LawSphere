package in.lawsphere.desktop.api;

public record DocumentIndexResponse(
        String documentId,
        String embeddingModel,
        int indexedChunks,
        int vectorDimensions,
        String status) {
}
