package net.dontcode.prj;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mongodb.client.model.FindOneAndReplaceOptions;
import com.mongodb.client.model.ReturnDocument;
import io.quarkus.mongodb.MongoClientName;
import io.quarkus.mongodb.reactive.ReactiveMongoClient;
import io.quarkus.mongodb.reactive.ReactiveMongoCollection;
import io.quarkus.mongodb.reactive.ReactiveMongoDatabase;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.Response;
import net.dontcode.core.repository.DontCodePluginModel;
import net.dontcode.core.repository.DontCodeRepositoryModel;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@ApplicationScoped
public class RepositoryService {
    private static final String FIELD_ID = DontCodeRepositoryModel.FIELD_ID;
    private static final String FIELD_REPOSITORY_NAME = DontCodeRepositoryModel.FIELD_REPOSITORY_NAME;
    private static final String FIELD_SCHEMA = DontCodeRepositoryModel.FIELD_SCHEMA;

    @Inject
    @MongoClientName("projects")
    ReactiveMongoClient mongoClient;

    @Inject
    ObjectMapper objectMapper;

    @ConfigProperty(name = "projects-database-name")
    String projectDbName;

    public Multi<DontCodeRepositoryModel> listRepositories(String dbName) {
        return getRepositories(dbName).find().map(this::toModel);
    }

    public Uni<Response> getRepository(String name, String dbName) {
        return getRepositories(dbName).find(byName(name)).toUni().map(document -> {
            if (document == null) {
                return Response.status(Response.Status.NOT_FOUND).build();
            }
            return Response.ok(toModel(document)).build();
        });
    }

    public Uni<Response> upsertRepository(String name, DontCodeRepositoryModel config, String dbName) {
        return saveRepository(name, config.forRepository(name), getRepositories(dbName), true);
    }

    public Uni<Response> deleteRepository(String name, String dbName) {
        return getRepositories(dbName).findOneAndDelete(byName(name)).map(document -> {
            if (document == null) {
                return Response.status(Response.Status.NOT_FOUND).build();
            }
            return Response.ok(toModel(document)).build();
        });
    }

    public Uni<Response> addPlugin(String name, DontCodePluginModel plugin, String dbName) {
        if (plugin == null || plugin.id() == null || plugin.id().isBlank()) {
            return Uni.createFrom().item(Response.status(Response.Status.BAD_REQUEST)
                    .entity("Plugin id is required").build());
        }
        ReactiveMongoCollection<Document> repositories = getRepositories(dbName);
        return repositories.find(byName(name)).toUni().chain(document -> {
            if (document == null) {
                return Uni.createFrom().item(Response.status(Response.Status.NOT_FOUND).build());
            }
            DontCodeRepositoryModel updated;
            try {
                updated = toModel(document).addPlugin(plugin);
            } catch (IllegalStateException e) {
                return Uni.createFrom().item(Response.status(Response.Status.CONFLICT)
                        .entity(e.getMessage()).build());
            }
            return saveRepository(name, updated, repositories, false);
        });
    }

    public Uni<Response> updatePlugin(String name, String pluginId, DontCodePluginModel plugin, String dbName) {
        if (pluginId == null || pluginId.isBlank() || plugin == null) {
            return Uni.createFrom().item(Response.status(Response.Status.BAD_REQUEST)
                    .entity("Plugin id is required").build());
        }
        ReactiveMongoCollection<Document> repositories = getRepositories(dbName);
        return repositories.find(byName(name)).toUni().chain(document -> {
            if (document == null) {
                return Uni.createFrom().item(Response.status(Response.Status.NOT_FOUND).build());
            }
            DontCodeRepositoryModel updated;
            try {
                updated = toModel(document).updatePlugin(pluginId, plugin);
            } catch (IllegalArgumentException e) {
                return Uni.createFrom().item(Response.status(Response.Status.NOT_FOUND)
                        .entity(e.getMessage()).build());
            }
            return saveRepository(name, updated, repositories, false);
        });
    }

    public Uni<Response> removePlugin(String name, String pluginId, String dbName) {
        if (pluginId == null || pluginId.isBlank()) {
            return Uni.createFrom().item(Response.status(Response.Status.BAD_REQUEST)
                    .entity("Plugin id is required").build());
        }
        ReactiveMongoCollection<Document> repositories = getRepositories(dbName);
        return repositories.find(byName(name)).toUni().chain(document -> {
            if (document == null) {
                return Uni.createFrom().item(Response.status(Response.Status.NOT_FOUND).build());
            }
            DontCodeRepositoryModel updated;
            try {
                updated = toModel(document).removePlugin(pluginId);
            } catch (IllegalArgumentException e) {
                return Uni.createFrom().item(Response.status(Response.Status.NOT_FOUND)
                        .entity(e.getMessage()).build());
            }
            return saveRepository(name, updated, repositories, false);
        });
    }

    protected Uni<Response> saveRepository(String name, DontCodeRepositoryModel config,
                                           ReactiveMongoCollection<Document> repositories, boolean upsert) {
        FindOneAndReplaceOptions options = new FindOneAndReplaceOptions()
                .returnDocument(ReturnDocument.AFTER)
                .upsert(upsert);
        return repositories.findOneAndReplace(byName(name), toDocument(config), options)
                .map(document -> {
                    if (document == null) {
                        return Response.status(Response.Status.NOT_FOUND).build();
                    }
                    return Response.ok(toModel(document)).build();
                });
    }

    protected Document byName(String name) {
        return new Document(FIELD_REPOSITORY_NAME, name);
    }

    protected DontCodeRepositoryModel toModel(Document document) {
        Document copy = new Document(document);
        Object id = copy.get(FIELD_ID);
        if (id instanceof ObjectId objectId) {
            copy.put(FIELD_ID, objectId.toHexString());
        } else if (id != null) {
            copy.put(FIELD_ID, String.valueOf(id));
        }
        return objectMapper.convertValue(toPlainValue(copy), DontCodeRepositoryModel.class);
    }

    @SuppressWarnings("unchecked")
    protected Map<String, Object> toPlainValue(Document document) {
        Map<String, Object> values = new LinkedHashMap<>();
        document.forEach((key, value) -> values.put(key, toPlainValue(value)));
        return values;
    }

    @SuppressWarnings("unchecked")
    protected Object toPlainValue(Object value) {
        if (value instanceof Document document) {
            return toPlainValue(document);
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> values = new LinkedHashMap<>();
            map.forEach((key, nested) -> values.put(String.valueOf(key), toPlainValue(nested)));
            return values;
        }
        if (value instanceof List<?> list) {
            return list.stream().map(this::toPlainValue).toList();
        }
        return value;
    }

    @SuppressWarnings("unchecked")
    protected Document toDocument(DontCodeRepositoryModel config) {
        Map<String, Object> values = objectMapper.convertValue(config, Map.class);
        Document document = new Document(values);
        // Let MongoDB manage the identifier; the repository name is the stable key.
        document.remove(FIELD_ID);
        // $schema is JSON-schema metadata: MongoDB does not allow '$' field names.
        document.remove(FIELD_SCHEMA);
        return document;
    }

    protected ReactiveMongoCollection<Document> getRepositories(String dbName) {
        return getDatabase(dbName).getCollection(DontCodeRepositoryModel.COLLECTION_NAME, Document.class);
    }

    protected ReactiveMongoDatabase getDatabase(String dbName) {
        if (dbName == null) dbName = projectDbName;
        return mongoClient.getDatabase(dbName);
    }
}
