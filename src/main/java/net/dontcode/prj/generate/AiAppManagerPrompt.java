package net.dontcode.prj.generate;

import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Loads the AI app manager system prompt from an external file when the service starts.
 * The file is deliberately kept outside the runner jar so it can be replaced on the
 * deployed instance (and the service restarted to pick up the new prompt).
 */
@ApplicationScoped
public class AiAppManagerPrompt {
    private static final Logger log = LoggerFactory.getLogger(AiAppManagerPrompt.class);

    @ConfigProperty(name = "ai-app-manager-prompt-file", defaultValue = "ai-app-manager.md")
    String promptFilePath;

    private String systemMessage;

    // Observing StartupEvent makes this bean start eagerly so a missing or
    // unreadable prompt file fails fast at startup rather than on first use.
    void onStartup(@Observes StartupEvent event) {
        // Loading happens in @PostConstruct when the bean is instantiated.
    }

    @PostConstruct
    void load() {
        Path path = Path.of(promptFilePath);
        try {
            systemMessage = Files.readString(path, StandardCharsets.UTF_8).trim();
            if (systemMessage.isEmpty()) {
                throw new IllegalStateException("AI app manager system prompt is empty: " + path.toAbsolutePath());
            }
            log.info("Loaded AI app manager system prompt from {}", path.toAbsolutePath());
        } catch (IOException e) {
            throw new IllegalStateException(
                    "Cannot load AI app manager system prompt from " + path.toAbsolutePath()
                            + ". Set ai-app-manager-prompt-file to a readable markdown file.", e);
        }
    }

    public String systemMessage() {
        return systemMessage;
    }
}
