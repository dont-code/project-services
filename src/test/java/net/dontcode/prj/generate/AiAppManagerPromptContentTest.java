package net.dontcode.prj.generate;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ensures the shipped system prompt covers all registered field types and project metadata. */
public class AiAppManagerPromptContentTest {

    @Test
    public void promptDocumentsAllFieldTypesAndImagePreservation() throws IOException {
        String prompt = Files.readString(Path.of("ai-app-manager.md"));

        // Every xt-type registered by the host plugins.
        for (String type : new String[]{
                "string", "number", "boolean", "date", "time", "date-time",
                "category", "markdown", "rich-text", "description",
                "currency", "country", "image", "link", "rating",
                "money-amount", "eur-amount", "usd-amount",
                "task-complete", "date-interval", "recurring-task", "task"}) {
            assertTrue(prompt.contains("\"" + type + "\""), "Prompt is missing field type " + type);
        }
        assertTrue(prompt.contains("[]"), "Prompt should document array field types");
        assertTrue(prompt.contains("\"imgUrl\""), "Prompt should document the project image URL");
        assertTrue(prompt.contains("Never remove, empty or replace \"imgUrl\""),
                "Prompt should explicitly protect imgUrl when editing");
    }
}
