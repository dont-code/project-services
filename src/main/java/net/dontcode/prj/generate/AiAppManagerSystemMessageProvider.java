package net.dontcode.prj.generate;

import io.quarkiverse.langchain4j.runtime.aiservice.SystemMessageProvider;
import io.quarkus.arc.Arc;

import java.util.Optional;

/**
 * Supplies the externalized AI app manager prompt to the LangChain4j AI service.
 * Quarkus instantiates system message providers with a no-arg constructor, so the
 * prompt itself is loaded at startup by {@link AiAppManagerPrompt}.
 */
public class AiAppManagerSystemMessageProvider implements SystemMessageProvider {

    @Override
    public Optional<String> getSystemMessage(Object memoryId) {
        return Optional.of(Arc.container().instance(AiAppManagerPrompt.class).get().systemMessage());
    }
}
