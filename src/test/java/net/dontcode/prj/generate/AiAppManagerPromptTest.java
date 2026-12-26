package net.dontcode.prj.generate;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@QuarkusTest
@TestProfile(AiAppManagerPromptTest.CustomPromptProfile.class)
public class AiAppManagerPromptTest {

    public static class CustomPromptProfile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("ai-app-manager-prompt-file", "src/test/resources/custom-ai-app-manager.md");
        }
    }

    @Inject
    AiAppManagerPrompt prompt;

    @Test
    public void loadsExternalPromptAtStartup() {
        assertEquals("Custom test system prompt", prompt.systemMessage());
        assertEquals("Custom test system prompt",
                new AiAppManagerSystemMessageProvider().getSystemMessage("memory-id").orElseThrow());
    }

    @Test
    public void failsFastWhenPromptFileIsMissing() {
        AiAppManagerPrompt missing = new AiAppManagerPrompt();
        missing.promptFilePath = "does-not-exist.md";
        assertThrows(IllegalStateException.class, missing::load);
    }
}
