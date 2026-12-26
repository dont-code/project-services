package net.dontcode.prj.generate;

import dev.langchain4j.service.MemoryId;
import io.quarkiverse.langchain4j.RegisterAiService;
import jakarta.enterprise.context.RequestScoped;

@RegisterAiService(systemMessageProviderSupplier = AiAppManagerSystemMessageProvider.class)
@RequestScoped
public interface GenerateProjectService {

    GenerateProjectModel generateProjectJson (@MemoryId String memoryId, String msg);
}
