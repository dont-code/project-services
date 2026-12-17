package net.dontcode.prj;

import io.quarkus.mongodb.MongoClientName;
import io.quarkus.mongodb.reactive.ReactiveMongoClient;
import io.quarkus.mongodb.reactive.ReactiveMongoCollection;
import io.quarkus.mongodb.reactive.ReactiveMongoDatabase;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Comparator;
import java.util.List;

/**
 * Stores project definitions, with one document per version.
 * <p>
 * Every version of the same project shares a stable {@code projectId}. Only one
 * version is {@code active} at a time and it is the one returned by the plain
 * project endpoints; updating a project inserts a new active version instead of
 * replacing the current document.
 * <p>
 * Documents created before versioning was introduced have neither a
 * {@code projectId}, a {@code version} nor an {@code active} flag. They are
 * treated as the one and only active version (version 1) and are migrated
 * lazily the first time they are updated.
 */
@ApplicationScoped
public class ProjectService {
    private static Logger log = LoggerFactory.getLogger(ProjectService.class);

    static final String FIELD_ID = "_id";
    static final String FIELD_NAME = "name";
    static final String FIELD_PROJECT_ID = "projectId";
    static final String FIELD_VERSION = "version";
    static final String FIELD_ACTIVE = "active";

    @Inject
    @MongoClientName("projects")
    ReactiveMongoClient mongoClient;

    @ConfigProperty(name = "projects-database-name")
    String projectDbName;

    public Multi<Document> listProjects (UriInfo info, String dbName) {
        log.debug("Hostname = {}, DbName Header = {}", info.getAbsolutePath(), dbName);
        Multi<Document> ret = getProjects(dbName).find(activeFilter()).map(document -> {
            normalize(document);
            changeIdToString(document);
            return document;
        });
        return ret;
    }

    /**
     * Returns the active version of a project.
     */
    public Uni<Response> getProject (String projectName, String dbName) {
        Uni<Response> ret = getProjects(dbName).find(activeFilter(projectName)).collect().asList().map(documents -> {
            Document document = latest(documents);
            if( document != null) {
                normalize(document);
                changeIdToString(document);
                return Response.ok(document).build();
            } else {
                return Response.status(Response.Status.NOT_FOUND).build();
            }
        });
        return ret;
    }

    /**
     * Lists every version of a project, newest first.
     */
    public Uni<Response> listVersions (String projectName, String dbName) {
        ReactiveMongoCollection<Document> projects = getProjects(dbName);
        return projects.find(new Document(FIELD_NAME, projectName)).collect().asList().chain(documents -> {
            if (documents.isEmpty()) {
                return Uni.createFrom().item(Response.status(Response.Status.NOT_FOUND).build());
            }
            Document reference = latest(documents);
            String projectId = reference.getString(FIELD_PROJECT_ID);
            if (projectId == null) {
                // Project created before versioning: it only has one version.
                sortByVersionDesc(documents);
                return Uni.createFrom().item(Response.ok(toJson(documents)).build());
            }
            return projects.find(new Document(FIELD_PROJECT_ID, projectId)).collect().asList().map(allVersions -> {
                sortByVersionDesc(allVersions);
                return Response.ok(toJson(allVersions)).build();
            });
        });
    }

    /**
     * Creates a new version of the project and makes it the active one.
     */
    public Uni<Response> updateProject (String projectName, String dbName, Document body) {
        ReactiveMongoCollection<Document> projects = getProjects(dbName);

        Document content = new Document(body);
        content.remove(FIELD_ID);
        String newName = content.getString(FIELD_NAME) != null ? content.getString(FIELD_NAME) : projectName;

        return findCurrentDocument(projects, projectName, body).chain(current -> {
            if (current == null) {
                return Uni.createFrom().item(Response.status(Response.Status.NOT_FOUND).build());
            }
            String projectId = current.getString(FIELD_PROJECT_ID);
            if (projectId != null) {
                return createNewVersion(projects, projectId, newName, content);
            }
            // Migrate the pre-versioning document then create version 2.
            projectId = current.getObjectId(FIELD_ID).toHexString();
            Document migration = new Document("$set", new Document(FIELD_PROJECT_ID, projectId)
                    .append(FIELD_VERSION, 1)
                    .append(FIELD_ACTIVE, true));
            String migratedProjectId = projectId;
            return projects.updateOne(new Document(FIELD_ID, current.getObjectId(FIELD_ID)), migration)
                    .chain(() -> createNewVersion(projects, migratedProjectId, newName, content));
        });
    }

    public Uni<Response> deleteProject (String projectName, String dbName) {
        ReactiveMongoCollection<Document> projects = getProjects(dbName);
        return findCurrentDocument(projects, projectName, null).chain(current -> {
            if (current == null) {
                return Uni.createFrom().item(Response.status(Response.Status.NOT_FOUND).build());
            }
            String projectId = current.getString(FIELD_PROJECT_ID);
            Document filter = (projectId != null) ?
                    new Document(FIELD_PROJECT_ID, projectId) :
                    new Document(FIELD_ID, current.getObjectId(FIELD_ID));
            return projects.deleteMany(filter).map(result -> {
                normalize(current);
                changeIdToString(current);
                return Response.ok(current).build();
            });
        });
    }

    /**
     * Makes an existing version of the project the active one.
     */
    public Uni<Response> activateVersion(String projectName, int version, String dbName) {
        ReactiveMongoCollection<Document> projects = getProjects(dbName);
        return findCurrentDocument(projects, projectName, null).chain(current -> {
            if (current == null) {
                return Uni.createFrom().item(Response.status(Response.Status.NOT_FOUND).build());
            }
            String projectId = current.getString(FIELD_PROJECT_ID);
            if (projectId == null) {
                // Legacy project: only version 1 exists.
                if (version != 1) {
                    return Uni.createFrom().item(Response.status(Response.Status.NOT_FOUND).build());
                }
                normalize(current);
                changeIdToString(current);
                return Uni.createFrom().item(Response.ok(current).build());
            }
            Document versionFilter = new Document(FIELD_PROJECT_ID, projectId).append(FIELD_VERSION, version);
            return projects.find(versionFilter).toUni().chain(target -> {
                if (target == null) {
                    return Uni.createFrom().item(Response.status(Response.Status.NOT_FOUND).build());
                }
                Document deactivate = new Document("$set", new Document(FIELD_ACTIVE, false));
                Document activate = new Document("$set", new Document(FIELD_ACTIVE, true));
                return projects.updateMany(new Document(FIELD_PROJECT_ID, projectId), deactivate)
                        .chain(() -> projects.updateOne(versionFilter, activate))
                        .chain(() -> projects.find(versionFilter).toUni().map(activated -> {
                            normalize(activated);
                            changeIdToString(activated);
                            return Response.ok(activated).build();
                        }));
            });
        });
    }

    public Uni<Response> insertProject(Document body,String dbName) {
        body.remove(FIELD_ID);
        body.put(FIELD_PROJECT_ID, new ObjectId().toHexString());
        body.put(FIELD_VERSION, 1);
        body.put(FIELD_ACTIVE, true);
        return getProjects(dbName).insertOne(body).map(result -> {
            changeIdToString(body);
            return Response.ok(body).build();
        });
    }

    protected Uni<Response> createNewVersion(ReactiveMongoCollection<Document> projects, String projectId,
                                             String newName, Document content) {
        return projects.find(new Document(FIELD_PROJECT_ID, projectId)).collect().asList().chain(versions -> {
            int nextVersion = versions.stream()
                    .map(this::versionOf)
                    .max(Comparator.naturalOrder())
                    .orElse(1) + 1;
            Document deactivate = new Document("$set", new Document(FIELD_ACTIVE, false));
            return projects.updateMany(new Document(FIELD_PROJECT_ID, projectId), deactivate).chain(() -> {
                Document newVersion = new Document(content);
                newVersion.put(FIELD_PROJECT_ID, projectId);
                newVersion.put(FIELD_VERSION, nextVersion);
                newVersion.put(FIELD_ACTIVE, true);
                newVersion.put(FIELD_NAME, newName);
                log.debug("Creating version {} of project {} ({})", nextVersion, newName, projectId);
                return projects.insertOne(newVersion).map(result -> {
                    changeIdToString(newVersion);
                    return Response.ok(newVersion).build();
                });
            });
        });
    }

    /**
     * Finds the document to update, delete or return: the active version first,
     * then the latest version, then the project referenced by {@code body._id}.
     */
    protected Uni<Document> findCurrentDocument(ReactiveMongoCollection<Document> projects, String projectName, Document body) {
        return projects.find(activeFilter(projectName)).toUni().chain(document -> {
            if (document != null) {
                return Uni.createFrom().item(document);
            }
            return projects.find(new Document(FIELD_NAME, projectName)).collect().asList().map(this::latest);
        }).chain(document -> {
            if (document != null || body == null || !(body.get(FIELD_ID) instanceof String bodyId)) {
                return Uni.createFrom().item(document);
            }
            ObjectId id;
            try {
                id = new ObjectId(bodyId);
            } catch (IllegalArgumentException invalidId) {
                return Uni.createFrom().item((Document) null);
            }
            return projects.find(new Document(FIELD_ID, id)).toUni();
        });
    }

    /**
     * Match the active version, including documents created before the
     * {@code active} flag existed (which are considered active).
     */
    protected Document activeFilter() {
        return new Document(FIELD_ACTIVE, new Document("$ne", false));
    }

    protected Document activeFilter(String projectName) {
        return activeFilter().append(FIELD_NAME, projectName);
    }

    protected Document latest(List<Document> documents) {
        return documents.stream()
                .max(Comparator.comparingInt(this::versionOf))
                .orElse(null);
    }

    protected void sortByVersionDesc(List<Document> documents) {
        documents.sort(Comparator.comparingInt(this::versionOf).reversed());
    }

    protected int versionOf(Document document) {
        Integer version = document.getInteger(FIELD_VERSION);
        return version != null ? version : 1;
    }

    protected void normalize(Document document) {
        if (document.get(FIELD_ACTIVE) == null) {
            document.put(FIELD_ACTIVE, true);
        }
        if (document.get(FIELD_VERSION) == null) {
            document.put(FIELD_VERSION, 1);
        }
    }

    protected List<Document> toJson(List<Document> documents) {
        documents.forEach(document -> {
            normalize(document);
            changeIdToString(document);
        });
        return documents;
    }

    protected void changeIdToString(Document body) {
        Object id = body.get(FIELD_ID);
        if (id instanceof ObjectId objectId) {
            body.put(FIELD_ID, objectId.toHexString());
        }
    }

    protected ReactiveMongoCollection<Document> getProjects(String dbName) {
        return getDatabase(dbName).getCollection("projects", Document.class);
    }

    protected ReactiveMongoDatabase getDatabase (String dbName) {
        if( dbName==null) dbName = projectDbName;
        return mongoClient.getDatabase(dbName);
    }

}
