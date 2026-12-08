package in.lawsphere.desktop.ui;

import in.lawsphere.desktop.api.AskResponse;
import in.lawsphere.desktop.api.DocumentIndexResponse;
import in.lawsphere.desktop.api.DocumentDeleteResponse;
import in.lawsphere.desktop.api.DocumentIngestResponse;
import in.lawsphere.desktop.api.DocumentListResponse;
import in.lawsphere.desktop.api.DocumentSummary;
import in.lawsphere.desktop.api.LocalAiClient;
import in.lawsphere.desktop.api.ModelList;
import in.lawsphere.desktop.api.SystemStatus;
import in.lawsphere.desktop.service.AiEngineProcessManager;
import javafx.concurrent.Task;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public final class DashboardController {
    private final DashboardView view;
    private final LocalAiClient client;
    private final AiEngineProcessManager processManager;

    public DashboardController(
            DashboardView view,
            LocalAiClient client,
            AiEngineProcessManager processManager) {
        this.view = view;
        this.client = client;
        this.processManager = processManager;
    }

    public void initialize() {
        view.setRefreshHandler(this::refresh);
        view.setAskHandler(this::ask);
        view.setExportHandler(this::exportAnswer);
        view.setLibraryHandlers(
                this::uploadDocument,
                this::ingestText,
                this::indexDocument,
                this::deleteDocument,
                this::refreshDocuments);
        refresh();
        refreshDocuments();
    }

    private void ask(DashboardView.AskSelection selection) {
        String question = selection.question();
        if (question == null || question.isBlank()) {
            view.showAskError("Enter a question to search your indexed sources.");
            return;
        }
        view.setAskLoading(true);
        Task<AskResponse> task = new Task<>() {
            @Override
            protected AskResponse call() {
                processManager.startIfNeeded();
                return client.ask(question.trim(), 5, selection.documentId());
            }
        };
        task.setOnSucceeded(event -> {
            view.showAnswer(task.getValue());
            view.setAskLoading(false);
        });
        task.setOnFailed(event -> {
            Throwable failure = task.getException();
            view.showAskError(failure == null ? "Unknown local answer error" : failure.getMessage());
            view.setAskLoading(false);
        });
        Thread worker = new Thread(task, "lawsphere-local-answer");
        worker.setDaemon(true);
        worker.start();
    }

    private void exportAnswer(DashboardView.ExportSelection selection) {
        try {
            Files.writeString(
                    selection.file(),
                    buildMarkdownReport(selection.response()),
                    StandardCharsets.UTF_8);
            view.showExportStatus("Saved answer and source excerpts to " + selection.file());
        } catch (IOException exception) {
            view.showExportStatus("Could not save the answer: " + exception.getMessage());
        }
    }

    private String buildMarkdownReport(AskResponse response) {
        StringBuilder report = new StringBuilder();
        report.append("# LawSphere research answer\n\n")
                .append("**Question:** ").append(response.query()).append("\n\n")
                .append("**Chat model:** ").append(response.chatModel()).append("  \n")
                .append("**Embedding model:** ").append(response.embeddingModel()).append("\n\n")
                .append("## Answer\n\n").append(response.answer()).append("\n\n");

        if (!response.citationWarnings().isEmpty()) {
            report.append("## Citation warnings\n\n");
            for (String warning : response.citationWarnings()) {
                report.append("- ").append(warning).append("\n");
            }
            report.append("\n");
        }

        report.append("## Retrieved source excerpts\n\n");
        for (int index = 0; index < response.sources().size(); index++) {
            var source = response.sources().get(index);
            report.append("### [S").append(index + 1).append("] ").append(source.title()).append("\n\n");
            if (source.source() != null && !source.source().isBlank()) {
                report.append("**Source:** ").append(source.source()).append("  \n");
            }
            if (source.sourceUrl() != null && !source.sourceUrl().isBlank()) {
                report.append("**Source URL:** <").append(source.sourceUrl()).append(">  \n");
            }
            if (source.pageNumber() != null) {
                report.append("**Page:** ").append(source.pageNumber()).append("  \n");
            }
            report.append("**Text offsets:** ").append(source.startOffset())
                    .append("–").append(source.endOffset()).append("\n\n");
            report.append("> ").append(source.text().replace("\n", "\n> ")).append("\n\n");
        }
        report.append("---\n\nResearch assistance only. Review legal information against authoritative sources.");
        return report.toString();
    }

    private void refresh() {
        view.setLoading(true);
        Task<DashboardData> task = new Task<>() {
            @Override
            protected DashboardData call() {
                processManager.startIfNeeded();
                return new DashboardData(client.getSystemStatus(), client.getModels());
            }
        };
        task.setOnSucceeded(event -> {
            DashboardData data = task.getValue();
            view.show(data.status(), data.models());
            view.setLoading(false);
        });
        task.setOnFailed(event -> {
            Throwable failure = task.getException();
            view.showError(failure == null ? "Unknown local service error" : failure.getMessage());
            view.setLoading(false);
        });
        Thread worker = new Thread(task, "lawsphere-service-check");
        worker.setDaemon(true);
        worker.start();
    }

    private void uploadDocument(DashboardView.UploadSelection selection) {
        view.setLibraryBusy(true);
        view.showLibraryMessage("Uploading and extracting document locally…");
        Task<DocumentIngestResponse> task = new Task<>() {
            @Override
            protected DocumentIngestResponse call() {
                processManager.startIfNeeded();
                return client.uploadDocument(
                        selection.file(), selection.title(), selection.source(), selection.sourceUrl());
            }
        };
        task.setOnSucceeded(event -> {
            DocumentIngestResponse result = task.getValue();
            view.showLibraryMessage("Stored “" + result.title() + "” with "
                    + result.chunkCount() + " searchable chunks. Index it to use the Ask tab.");
            view.setLibraryBusy(false);
            refreshDocuments();
        });
        task.setOnFailed(event -> {
            Throwable failure = task.getException();
            view.showLibraryMessage(failure == null ? "Document upload failed." : failure.getMessage());
            view.setLibraryBusy(false);
        });
        startTask(task, "lawsphere-document-upload");
    }

    private void indexDocument(DocumentSummary document) {
        view.setLibraryBusy(true);
        view.showLibraryMessage("Embedding and indexing “" + document.title() + "”…");
        Task<DocumentIndexResponse> task = new Task<>() {
            @Override
            protected DocumentIndexResponse call() {
                processManager.startIfNeeded();
                return client.indexDocument(document.id());
            }
        };
        task.setOnSucceeded(event -> {
            DocumentIndexResponse result = task.getValue();
            view.showLibraryMessage("Indexed " + result.indexedChunks() + " chunks with "
                    + result.embeddingModel() + ".");
            view.setLibraryBusy(false);
            refreshDocuments();
        });
        task.setOnFailed(event -> {
            Throwable failure = task.getException();
            view.showLibraryMessage(failure == null ? "Document indexing failed." : failure.getMessage());
            view.setLibraryBusy(false);
        });
        startTask(task, "lawsphere-document-index");
    }

    private void ingestText(DashboardView.TextIngestSelection selection) {
        view.setLibraryBusy(true);
        view.showLibraryMessage("Storing text and creating citation-aware chunks locally…");
        Task<DocumentIngestResponse> task = new Task<>() {
            @Override
            protected DocumentIngestResponse call() {
                processManager.startIfNeeded();
                return client.ingestText(
                        selection.title(), selection.source(), selection.sourceUrl(), selection.content());
            }
        };
        task.setOnSucceeded(event -> {
            DocumentIngestResponse result = task.getValue();
            view.clearPastedText();
            view.showLibraryMessage("Stored “" + result.title() + "” with "
                    + result.chunkCount() + " searchable chunks. Index it to use the Ask tab.");
            view.setLibraryBusy(false);
            refreshDocuments();
        });
        task.setOnFailed(event -> {
            Throwable failure = task.getException();
            view.showLibraryMessage(failure == null ? "Text ingestion failed." : failure.getMessage());
            view.setLibraryBusy(false);
        });
        startTask(task, "lawsphere-text-ingestion");
    }

    private void deleteDocument(DocumentSummary document) {
        view.setLibraryBusy(true);
        view.showLibraryMessage("Removing “" + document.title() + "” and its local index…");
        Task<DocumentDeleteResponse> task = new Task<>() {
            @Override
            protected DocumentDeleteResponse call() {
                processManager.startIfNeeded();
                return client.deleteDocument(document.id());
            }
        };
        task.setOnSucceeded(event -> {
            DocumentDeleteResponse result = task.getValue();
            view.showLibraryMessage(result.originalFileDeleted()
                    ? "Deleted “" + document.title() + "” and removed its stored data."
                    : "Deleted “" + document.title()
                            + "” from the library, but could not remove its original file.");
            view.setLibraryBusy(false);
            refreshDocuments();
        });
        task.setOnFailed(event -> {
            Throwable failure = task.getException();
            view.showLibraryMessage(failure == null ? "Document deletion failed." : failure.getMessage());
            view.setLibraryBusy(false);
        });
        startTask(task, "lawsphere-document-delete");
    }

    private void refreshDocuments() {
        view.setLibraryBusy(true);
        Task<DocumentListResponse> task = new Task<>() {
            @Override
            protected DocumentListResponse call() {
                processManager.startIfNeeded();
                return client.listDocuments();
            }
        };
        task.setOnSucceeded(event -> {
            view.showDocuments(task.getValue().documents());
            view.setLibraryBusy(false);
        });
        task.setOnFailed(event -> {
            Throwable failure = task.getException();
            view.showLibraryMessage(failure == null
                    ? "Could not load the document library." : failure.getMessage());
            view.setLibraryBusy(false);
        });
        startTask(task, "lawsphere-document-list");
    }

    private void startTask(Task<?> task, String threadName) {
        Thread worker = new Thread(task, threadName);
        worker.setDaemon(true);
        worker.start();
    }

    private record DashboardData(SystemStatus status, ModelList models) {
    }
}
