package in.lawsphere.desktop.ui;

import in.lawsphere.desktop.api.AskResponse;
import in.lawsphere.desktop.api.DocumentSummary;
import in.lawsphere.desktop.api.ModelList;
import in.lawsphere.desktop.api.SystemStatus;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.FileChooser;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

public final class DashboardView extends BorderPane {
    private final Label apiValue = new Label("Starting…");
    private final Label sqliteValue = new Label("—");
    private final Label ollamaValue = new Label("—");
    private final Label summary = new Label("Connecting to the local AI service");
    private final Label error = new Label();
    private final ListView<String> models = new ListView<>();
    private final Button refreshButton = new Button("Refresh status");
    private final TextField question = new TextField();
    private final Button askButton = new Button("Ask local sources");
    private final TextArea answer = new TextArea();
    private final ListView<String> citations = new ListView<>();
    private final Label askError = new Label();
    private final Label citationWarning = new Label();
    private final Label citationNote = new Label(
            "Citation checks only validate marker numbers; verify the answer against the source passages.");
    private final Label legalResearchNotice = new Label(
            "Research assistance only. Verify legal information against authoritative, current sources; this is not legal advice.");
    private final Label exportStatus = new Label();
    private final Button exportButton = new Button("Save answer as Markdown");
    private final ComboBox<DocumentSummary> askSourceScope = new ComboBox<>();
    private final TextField documentTitle = new TextField();
    private final TextField documentSource = new TextField();
    private final TextField documentSourceUrl = new TextField();
    private final Label selectedFileLabel = new Label("No file selected");
    private final Label libraryMessage = new Label();
    private final ListView<DocumentSummary> documents = new ListView<>();
    private final Button uploadButton = new Button("Upload PDF/DOCX/TXT");
    private final TextField pastedTextTitle = new TextField();
    private final TextField pastedTextSource = new TextField();
    private final TextField pastedTextSourceUrl = new TextField();
    private final TextArea pastedTextContent = new TextArea();
    private final Button ingestTextButton = new Button("Store text and create chunks");
    private final Button refreshDocumentsButton = new Button("Refresh library");
    private final Button indexButton = new Button("Index or reindex selected document");
    private final Button deleteButton = new Button("Delete selected document");
    private Path selectedFile;
    private AskResponse latestResponse;

    public DashboardView() {
        getStyleClass().add("app-root");
        setTop(createHeader());
        setCenter(createTabs());
        setBottom(createFooter());
    }

    private TabPane createTabs() {
        TabPane tabs = new TabPane();
        Tab overview = new Tab("System overview", createContent());
        overview.setClosable(false);
        Tab ask = new Tab("Ask", createAskContent());
        ask.setClosable(false);
        Tab library = new Tab("Library", createLibraryContent());
        library.setClosable(false);
        tabs.getTabs().setAll(overview, ask, library);
        return tabs;
    }

    private VBox createLibraryContent() {
        Label heading = new Label("Local document library");
        heading.getStyleClass().add("section-heading");
        Label note = new Label("Add a source, then index it before using the Ask tab.");
        note.getStyleClass().add("subtitle");
        TabPane ingestTabs = new TabPane();
        Tab fileTab = new Tab("PDF / DOCX / TXT", createFileUploadPane());
        fileTab.setClosable(false);
        Tab textTab = new Tab("Paste text", createPastedTextPane());
        textTab.setClosable(false);
        ingestTabs.getTabs().setAll(fileTab, textTab);
        documents.setPlaceholder(new Label("No documents ingested yet."));
        documents.setCellFactory(list -> new javafx.scene.control.ListCell<>() {
            @Override
            protected void updateItem(DocumentSummary item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null
                        : item.title() + " · " + item.documentType().toUpperCase()
                                + " · " + item.chunkCount() + " chunks · "
                                + indexingStatus(item));
            }
        });
        documents.getSelectionModel().selectedItemProperty().addListener(
                (observable, previous, selected) -> {
                    indexButton.setDisable(selected == null);
                    deleteButton.setDisable(selected == null);
                });
        indexButton.setDisable(true);
        deleteButton.setDisable(true);
        libraryMessage.getStyleClass().add("summary");
        libraryMessage.setWrapText(true);
        VBox content = new VBox(12, heading, note, ingestTabs, libraryMessage,
                new Label("Stored documents"), documents,
                new HBox(10, refreshDocumentsButton, indexButton, deleteButton));
        content.setPadding(new Insets(20, 36, 24, 36));
        VBox.setVgrow(documents, Priority.ALWAYS);
        return content;
    }

    private VBox createFileUploadPane() {
        documentTitle.setPromptText("Document title (optional)");
        documentSource.setPromptText("Source reference (optional)");
        documentSourceUrl.setPromptText("Official source URL (optional)");
        selectedFileLabel.getStyleClass().add("summary");
        uploadButton.getStyleClass().add("secondary-button");
        refreshDocumentsButton.getStyleClass().add("secondary-button");
        indexButton.getStyleClass().add("secondary-button");
        deleteButton.getStyleClass().add("secondary-button");
        VBox content = new VBox(10, documentTitle, documentSource, documentSourceUrl,
                selectedFileLabel, uploadButton);
        content.setPadding(new Insets(12));
        return content;
    }

    private VBox createPastedTextPane() {
        pastedTextTitle.setPromptText("Document title");
        pastedTextSource.setPromptText("Source reference (optional)");
        pastedTextSourceUrl.setPromptText("Official source URL (optional)");
        pastedTextContent.setPromptText("Paste or type source text here (up to 2 million characters).");
        pastedTextContent.setWrapText(true);
        ingestTextButton.getStyleClass().add("secondary-button");
        VBox.setVgrow(pastedTextContent, Priority.ALWAYS);
        VBox content = new VBox(10, pastedTextTitle, pastedTextSource, pastedTextSourceUrl,
                pastedTextContent, ingestTextButton);
        content.setPadding(new Insets(12));
        VBox.setVgrow(pastedTextContent, Priority.ALWAYS);
        return content;
    }

    private VBox createAskContent() {
        Label heading = new Label("Ask your indexed sources");
        heading.getStyleClass().add("section-heading");
        Label note = new Label("Answers use local Ollama models and include the retrieved source passages.");
        note.getStyleClass().add("subtitle");
        askSourceScope.setPromptText("All indexed sources");
        askSourceScope.setConverter(new StringConverter<>() {
            @Override
            public String toString(DocumentSummary document) {
                return document == null ? "" : formatScope(document);
            }

            @Override
            public DocumentSummary fromString(String value) {
                return null;
            }
        });
        askSourceScope.setCellFactory(list -> new javafx.scene.control.ListCell<>() {
            @Override
            protected void updateItem(DocumentSummary item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : formatScope(item));
            }
        });
        askSourceScope.setButtonCell(new javafx.scene.control.ListCell<>() {
            @Override
            protected void updateItem(DocumentSummary item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? "All indexed sources" : formatScope(item));
            }
        });
        question.setPromptText("Ask a question about your indexed legal materials");
        askButton.getStyleClass().add("secondary-button");
        answer.setEditable(false);
        answer.setWrapText(true);
        answer.setPromptText("Your answer will appear here.");
        VBox.setVgrow(answer, Priority.ALWAYS);
        citations.setPlaceholder(new Label("Source passages will appear here."));
        VBox.setVgrow(citations, Priority.ALWAYS);
        askError.getStyleClass().add("error-message");
        askError.setWrapText(true);
        citationWarning.getStyleClass().add("summary");
        citationWarning.setWrapText(true);
        citationNote.getStyleClass().add("subtitle");
        citationNote.setWrapText(true);
        legalResearchNotice.getStyleClass().add("subtitle");
        legalResearchNotice.setWrapText(true);
        exportStatus.getStyleClass().add("summary");
        exportStatus.setWrapText(true);
        exportButton.getStyleClass().add("secondary-button");
        exportButton.setDisable(true);
        VBox content = new VBox(12, heading, note, new Label("Search within (optional)"),
                askSourceScope, question, askButton, askError,
                new Label("Answer"), answer, legalResearchNotice, citationWarning, citationNote,
                new Label("Retrieved sources"), citations, exportButton, exportStatus);
        content.setPadding(new Insets(20, 36, 24, 36));
        VBox.setVgrow(answer, Priority.ALWAYS);
        VBox.setVgrow(citations, Priority.ALWAYS);
        return content;
    }

    private HBox createHeader() {
        Label brand = new Label("LawSphere");
        brand.getStyleClass().add("brand");
        Label subtitle = new Label("Private, local legal research workspace");
        subtitle.getStyleClass().add("subtitle");

        VBox titles = new VBox(5, brand, subtitle);
        refreshButton.getStyleClass().add("secondary-button");
        HBox header = new HBox(titles, refreshButton);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setSpacing(24);
        header.setPadding(new Insets(28, 36, 26, 36));
        HBox.setHgrow(titles, Priority.ALWAYS);
        return header;
    }

    private VBox createContent() {
        Label heading = new Label("System overview");
        heading.getStyleClass().add("section-heading");
        summary.getStyleClass().add("summary");
        summary.setWrapText(true);

        HBox cards = new HBox(14,
                createStatusCard("AI service", apiValue),
                createStatusCard("Local database", sqliteValue),
                createStatusCard("Ollama runtime", ollamaValue));
        for (var child : cards.getChildren()) {
            HBox.setHgrow(child, Priority.ALWAYS);
        }

        Label modelsHeading = new Label("Installed local models");
        modelsHeading.getStyleClass().add("section-heading");
        models.setPlaceholder(new Label("Model names will appear here when Ollama is available."));
        models.getStyleClass().add("model-list");
        VBox.setVgrow(models, Priority.ALWAYS);

        error.getStyleClass().add("error-message");
        error.setWrapText(true);
        VBox content = new VBox(18, heading, summary, cards, modelsHeading, models, error);
        content.setPadding(new Insets(12, 36, 24, 36));
        VBox.setVgrow(models, Priority.ALWAYS);
        return content;
    }

    private VBox createStatusCard(String title, Label value) {
        Label label = new Label(title);
        label.getStyleClass().add("card-title");
        value.getStyleClass().add("card-value");
        VBox card = new VBox(12, label, value);
        card.getStyleClass().add("status-card");
        card.setPadding(new Insets(18));
        card.setMinHeight(100);
        return card;
    }

    private HBox createFooter() {
        Label privacy = new Label("Your documents and questions stay on this device.");
        privacy.getStyleClass().add("footer-text");
        HBox footer = new HBox(privacy);
        footer.setPadding(new Insets(14, 36, 18, 36));
        return footer;
    }

    public void setRefreshHandler(Runnable handler) {
        refreshButton.setOnAction(event -> handler.run());
    }

    public void setAskHandler(Consumer<AskSelection> handler) {
        askButton.setOnAction(event -> handler.accept(currentAskSelection()));
        question.setOnAction(event -> handler.accept(currentAskSelection()));
    }

    public void setExportHandler(Consumer<ExportSelection> handler) {
        exportButton.setOnAction(event -> {
            if (latestResponse == null) {
                return;
            }
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Save grounded answer");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                    "Markdown file", "*.md"));
            chooser.setInitialFileName("lawsphere-answer.md");
            var file = chooser.showSaveDialog(getScene() == null ? null : getScene().getWindow());
            if (file != null) {
                handler.accept(new ExportSelection(file.toPath(), latestResponse));
            }
        });
    }

    private AskSelection currentAskSelection() {
        DocumentSummary scope = askSourceScope.getValue();
        return new AskSelection(question.getText(), scope == null ? null : scope.id());
    }

    private String formatScope(DocumentSummary document) {
        return document.title() + " (" + document.documentType().toUpperCase() + ")";
    }

    private String indexingStatus(DocumentSummary document) {
        if (document.indexed()) {
            return "indexed with " + document.indexedModel();
        }
        if (document.indexedModel() != null && !document.indexedModel().isBlank()) {
            return "needs reindexing (last: " + document.indexedModel() + ")";
        }
        return "needs indexing";
    }

    public void setLibraryHandlers(
            Consumer<UploadSelection> uploadHandler,
            Consumer<TextIngestSelection> textHandler,
            Consumer<DocumentSummary> indexHandler,
            Consumer<DocumentSummary> deleteHandler,
            Runnable refreshHandler) {
        uploadButton.setOnAction(event -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Choose a legal document");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                    "PDF, Word, and UTF-8 text documents", "*.pdf", "*.docx", "*.txt"));
            var file = chooser.showOpenDialog(getScene() == null ? null : getScene().getWindow());
            if (file == null) {
                return;
            }
            selectedFile = file.toPath();
            selectedFileLabel.setText(file.getName());
            if (documentTitle.getText().isBlank()) {
                String name = file.getName();
                int extensionPosition = name.lastIndexOf('.');
                documentTitle.setText(extensionPosition > 0 ? name.substring(0, extensionPosition) : name);
            }
            uploadHandler.accept(new UploadSelection(
                    selectedFile, documentTitle.getText(), documentSource.getText(),
                    documentSourceUrl.getText()));
        });
        ingestTextButton.setOnAction(event -> textHandler.accept(new TextIngestSelection(
                pastedTextTitle.getText(), pastedTextSource.getText(), pastedTextSourceUrl.getText(),
                pastedTextContent.getText())));
        indexButton.setOnAction(event -> {
            DocumentSummary selected = documents.getSelectionModel().getSelectedItem();
            if (selected != null) {
                indexHandler.accept(selected);
            }
        });
        deleteButton.setOnAction(event -> {
            DocumentSummary selected = documents.getSelectionModel().getSelectedItem();
            if (selected == null) {
                return;
            }
            Alert confirmation = new Alert(
                    Alert.AlertType.CONFIRMATION,
                    "Delete “" + selected.title()
                            + "” and remove its stored original, chunks, and vectors?",
                    ButtonType.CANCEL,
                    ButtonType.OK);
            confirmation.setTitle("Delete local document");
            confirmation.setHeaderText("This removes the document from LawSphere.");
            if (getScene() != null) {
                confirmation.initOwner(getScene().getWindow());
            }
            if (confirmation.showAndWait().filter(ButtonType.OK::equals).isPresent()) {
                deleteHandler.accept(selected);
            }
        });
        refreshDocumentsButton.setOnAction(event -> refreshHandler.run());
    }

    public void showDocuments(List<DocumentSummary> storedDocuments) {
        documents.getItems().setAll(storedDocuments);
        askSourceScope.getItems().setAll(
                storedDocuments.stream().filter(DocumentSummary::indexed).toList());
        askSourceScope.setValue(null);
    }

    public void setLibraryBusy(boolean busy) {
        uploadButton.setDisable(busy);
        documentTitle.setDisable(busy);
        documentSource.setDisable(busy);
        documentSourceUrl.setDisable(busy);
        ingestTextButton.setDisable(busy);
        pastedTextTitle.setDisable(busy);
        pastedTextSource.setDisable(busy);
        pastedTextSourceUrl.setDisable(busy);
        pastedTextContent.setDisable(busy);
        refreshDocumentsButton.setDisable(busy);
        documents.setDisable(busy);
        indexButton.setDisable(busy || documents.getSelectionModel().getSelectedItem() == null);
        deleteButton.setDisable(busy || documents.getSelectionModel().getSelectedItem() == null);
    }

    public void showLibraryMessage(String message) {
        libraryMessage.setText(message);
    }

    public record UploadSelection(Path file, String title, String source, String sourceUrl) {
    }

    public record TextIngestSelection(String title, String source, String sourceUrl, String content) {
    }

    public record AskSelection(String question, String documentId) {
    }

    public record ExportSelection(Path file, AskResponse response) {
    }

    public void clearPastedText() {
        pastedTextTitle.clear();
        pastedTextSource.clear();
        pastedTextSourceUrl.clear();
        pastedTextContent.clear();
    }

    public void setAskLoading(boolean loading) {
        askButton.setDisable(loading);
        question.setDisable(loading);
        askButton.setText(loading ? "Searching and generating…" : "Ask local sources");
        if (loading) {
            latestResponse = null;
            exportButton.setDisable(true);
            exportStatus.setText("");
            answer.clear();
            citations.getItems().clear();
            askError.setText("");
            citationWarning.setText("");
        }
    }

    public void showAnswer(AskResponse response) {
        latestResponse = response;
        exportButton.setDisable(false);
        answer.setText(response.answer());
        citationWarning.setText(response.citationWarnings().isEmpty()
                ? ""
                : String.join(System.lineSeparator(), response.citationWarnings()));
        citations.getItems().setAll(java.util.stream.IntStream.range(0, response.sources().size())
                .mapToObj(index -> formatCitation(index + 1, response.sources().get(index)))
                .toList());
        askError.setText("");
    }

    private String formatCitation(int index, in.lawsphere.desktop.api.SourceCitation source) {
        String location = source.pageNumber() == null ? "" : " · page " + source.pageNumber();
        String reference = source.source() == null || source.source().isBlank()
                ? source.title()
                : source.title() + " · " + source.source();
        if (source.sourceUrl() != null && !source.sourceUrl().isBlank()) {
            reference += " · " + source.sourceUrl();
        }
        return "[S" + index + "] " + reference + location + System.lineSeparator() + source.text();
    }

    public void showAskError(String message) {
        askError.setText(message);
    }

    public void showExportStatus(String message) {
        exportStatus.setText(message);
    }

    public void setLoading(boolean loading) {
        refreshButton.setDisable(loading);
        refreshButton.setText(loading ? "Checking…" : "Refresh status");
        if (loading) {
            summary.setText("Connecting to the local AI service");
            error.setText("");
        }
    }

    public void show(SystemStatus status, ModelList modelList) {
        apiValue.setText(status.status().toUpperCase());
        sqliteValue.setText(status.sqlite().toUpperCase());
        ollamaValue.setText(modelList.ollama().toUpperCase());
        String runtimeMessage = "available".equals(modelList.ollama())
                ? "Ollama is ready with " + modelList.models().size() + " installed model(s)."
                : "Ollama is unavailable. Start the local Ollama runtime to use model features.";
        String embeddingMessage = !"available".equals(modelList.ollama())
                ? "Embedding model status unavailable: " + modelList.embeddingModel()
                : modelList.embeddingModelInstalled()
                        ? "Embedding model ready: " + modelList.embeddingModel()
                        : "Embedding model missing: run ollama pull " + modelList.embeddingModel();
        String chatMessage = !"available".equals(modelList.ollama())
                ? "Chat model status unavailable: " + modelList.chatModel()
                : modelList.chatModelInstalled()
                        ? "Chat model ready: " + modelList.chatModel()
                        : "Chat model missing: run ollama pull " + modelList.chatModel();
        summary.setText(runtimeMessage + System.lineSeparator()
                + embeddingMessage + System.lineSeparator() + chatMessage);
        models.getItems().setAll(modelList.models());
        error.setText("");
    }

    public void showError(String message) {
        apiValue.setText("UNAVAILABLE");
        summary.setText("The local AI service could not be reached.");
        error.setText(message + System.lineSeparator() + System.lineSeparator()
                + "From the project folder, run .\\scripts\\setup-python.ps1 to install backend dependencies. "
                + "See README.md for Python, Java, and Maven prerequisites.");
    }
}
