package in.lawsphere.desktop.api;

import java.util.List;

public record ModelList(
        String ollama,
        List<String> models,
        String embeddingModel,
        String chatModel,
        boolean embeddingModelInstalled,
        boolean chatModelInstalled) {
}
