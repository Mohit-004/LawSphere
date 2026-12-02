package in.lawsphere.desktop.api;

public record DocumentDeleteResponse(
        String documentId,
        String status,
        boolean originalFileDeleted) {
}
