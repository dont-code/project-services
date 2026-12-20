package net.dontcode.prj;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.FindOneAndReplaceOptions;
import com.mongodb.client.model.ReturnDocument;
import com.mongodb.client.model.Updates;
import io.quarkus.mongodb.MongoClientName;
import io.quarkus.mongodb.reactive.ReactiveMongoClient;
import io.quarkus.mongodb.reactive.ReactiveMongoCollection;
import io.quarkus.mongodb.reactive.ReactiveMongoDatabase;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.Response;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@ApplicationScoped
public class RepositoryService {
    private static Logger log = LoggerFactory.getLogger(RepositoryService.class);

    static final String FIELD_ID = "_id";
    static final String FIELD_NAME = "name";
    static final String FIELD_REPOSITORY_NAME = "repositoryName";
    static final String FIELD_PLUGINS = "plugins";
    static final String FIELD_PLUGIN_ID = "id";

    @Inject
    @MongoClientName("projects")
    ReactiveMongoClient mongoClient;

    @ConfigProperty(name = "projects-database-name")
    String projectDbName;

    public Multi<Document> listRepositories(String dbName) {
        return getRepositories(dbName).find().map(this::toJson);
    }

    public Uni<Response> getRepository(String name, String dbName) {
        return getRepositories(dbName).find(new Document(FIELD_REPOSITORY_NAME, name)).toUni().map(document -> {
            if (document == null) {
                return Response.status(Response.Status.NOT_FOUND).build();
            }
            return Response.ok(toJson(document)).build();
        });
    }

    public Uni<Response> upsertRepository(String name, Document body, String dbName) {
        Document content = new Document(body);
        content.remove(FIELD_ID);
        if (content.getString(FIELD_NAME) == null) content.put(FIELD_NAME, name);
        content.put(FIELD_REPOSITORY_NAME, name);
        normalizePlugins(content);
        FindOneAndReplaceOptions options = new FindOneAndReplaceOptions().upsert(true).returnDocument(ReturnDocument.AFTER);
        return getRepositories(dbName).findOneAndReplace(new Document(FIELD_REPOSITORY_NAME, name), content, options)
                .chain(result -> {
                    // findOneAndReplace with upsert may return null when it inserted; re-read to be safe
                    if (result != null) {
                        return Uni.createFrom().item(Response.ok(toJson(result)).build());
                    }
                    return getRepositories(dbName).find(new Document(FIELD_REPOSITORY_NAME, name)).toUni()
                            .map(doc -> Response.ok(toJson(doc)).build());
                });
    }

    public Uni<Response> deleteRepository(String name, String dbName) {
        return getRepositories(dbName).findOneAndDelete(new Document(FIELD_REPOSITORY_NAME, name)).map(document -> {
            if (document == null) {
                return Response.status(Response.Status.NOT_FOUND).build();
            }
            return Response.ok(toJson(document)).build();
        });
    }

    public Uni<Response> addPlugin(String name, Document plugin, String dbName) {
        String pluginId = pluginId(plugin);
        if (pluginId == null || pluginId.isBlank()) {
            return Uni.createFrom().item(Response.status(Response.Status.BAD_REQUEST).entity("Plugin id is required").build());
        }
        ReactiveMongoCollection<Document> repos = getRepositories(dbName);
        return repos.find(new Document(FIELD_REPOSITORY_NAME, name)).toUni().chain(repo -> {
            if (repo == null) {
                return Uni.createFrom().item(Response.status(Response.Status.NOT_FOUND).build());
            }
            List<Document> plugins = pluginsOf(repo);
            boolean exists = plugins.stream().anyMatch(p -> pluginId.equals(pluginId(p)));
            if (exists) {
                return Uni.createFrom().item(Response.status(Response.Status.CONFLICT).entity("Plugin already exists: " + pluginId).build());
            }
            plugins.add(new Document(plugin));
            Bson update = Updates.set(FIELD_PLUGINS, plugins);
            return repos.findOneAndUpdate(new Document(FIELD_REPOSITORY_NAME, name), update,
                    new com.mongodb.client.model.FindOneAndUpdateOptions().returnDocument(ReturnDocument.AFTER))
                    .map(updated -> Response.ok(toJson(updated)).build());
        });
    }

    public Uni<Response> updatePlugin(String name, String pluginId, Document plugin, String dbName) {
        Document content = new Document(plugin);
        content.put(FIELD_PLUGIN_ID, pluginId);
        ReactiveMongoCollection<Document> repos = getRepositories(dbName);
        return repos.find(new Document(FIELD_REPOSITORY_NAME, name)).toUni().chain(repo -> {
            if (repo == null) {
                return Uni.createFrom().item(Response.status(Response.Status.NOT_FOUND).build());
            }
            List<Document> plugins = pluginsOf(repo);
            int index = indexOfPlugin(plugins, pluginId);
            if (index < 0) {
                return Uni.createFrom().item(Response.status(Response.Status.NOT_FOUND).entity("Plugin not found: " + pluginId).build());
            }
            plugins.set(index, content);
            Bson update = Updates.set(FIELD_PLUGINS, plugins);
            return repos.findOneAndUpdate(new Document(FIELD_REPOSITORY_NAME, name), update,
                    new com.mongodb.client.model.FindOneAndUpdateOptions().returnDocument(ReturnDocument.AFTER))
                    .map(updated -> Response.ok(toJson(updated)).build());
        });
    }

    public Uni<Response> removePlugin(String name, String pluginId, String dbName) {
        ReactiveMongoCollection<Document> repos = getRepositories(dbName);
        return repos.find(new Document(FIELD_REPOSITORY_NAME, name)).toUni().chain(repo -> {
            if (repo == null) {
                return Uni.createFrom().item(Response.status(Response.Status.NOT_FOUND).build());
            }
            List<Document> plugins = pluginsOf(repo);
            int index = indexOfPlugin(plugins, pluginId);
            if (index < 0) {
                return Uni.createFrom().item(Response.status(Response.Status.NOT_FOUND).entity("Plugin not found: " + pluginId).build());
            }
            plugins.remove(index);
            Bson update = Updates.set(FIELD_PLUGINS, plugins);
            return repos.findOneAndUpdate(new Document(FIELD_REPOSITORY_NAME, name), update,
                    new com.mongodb.client.model.FindOneAndUpdateOptions().returnDocument(ReturnDocument.AFTER))
                    .map(updated -> Response.ok(toJson(updated)).build());
        });
    }

    protected int indexOfPlugin(List<Document> plugins, String pluginId) {
        for (int i = 0; i < plugins.size(); i++) {
            if (pluginId.equals(pluginId(plugins.get(i)))) {
                return i;
            }
        }
        return -1;
    }

    protected String pluginId(Document plugin) {
        Object id = plugin.get(FIELD_PLUGIN_ID);
        return id != null ? String.valueOf(id) : null;
    }

    @SuppressWarnings("unchecked")
    protected List<Document> pluginsOf(Document repo) {
        Object plugins = repo.get(FIELD_PLUGINS);
        if (plugins instanceof List<?> list) {
            List<Document> result = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof Document doc) {
                    result.add(new Document(doc));
                } else if (item instanceof Map<?, ?> map) {
                    result.add(new Document((Map<String, Object>) map));
                }
            }
            return result;
        }
        return new ArrayList<>();
    }

    protected void normalizePlugins(Document content) {
        // Ensure plugins is a list of Documents (driver will handle, but keep ids stable)
        Object plugins = content.get(FIELD_PLUGINS);
        if (plugins instanceof List<?> list) {
            List<Document> normalized = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof Document doc) {
                    normalized.add(doc);
                } else if (item instanceof Map<?, ?> map) {
                    normalized.add(new Document((Map<String, Object>) map));
                }
            }
            content.put(FIELD_PLUGINS, normalized);
        }
    }

    protected Document toJson(Document document) {
        changeIdToString(document);
        // also normalize plugin subdocs? no need
        return document;
    }

    protected void changeIdToString(Document body) {
        Object id = body.get(FIELD_ID);
        if (id instanceof ObjectId objectId) {
            body.put(FIELD_ID, objectId.toHexString());
        }
    }

    protected ReactiveMongoCollection<Document> getRepositories(String dbName) {
        return getDatabase(dbName).getCollection("repositories", Document.class);
    }

    protected ReactiveMongoDatabase getDatabase (String dbName) {
        if( dbName==null) dbName = projectDbName;
        return mongoClient.getDatabase(dbName);
    }
}
