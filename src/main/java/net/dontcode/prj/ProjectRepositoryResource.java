package net.dontcode.prj;

import io.smallrye.common.annotation.Blocking;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import net.dontcode.core.repository.DontCodePluginModel;
import net.dontcode.core.repository.DontCodeRepositoryModel;

/**
 * Exposes the repository API below the project service path. This lets the
 * host app use the existing {@code /api/project} YunoHost proxy route.
 */
@Path("/project/repository")
@ApplicationScoped
public class ProjectRepositoryResource {

    @Inject
    RepositoryService repositoryService;

    @GET
    @Path("/")
    @Produces(MediaType.APPLICATION_JSON)
    public Multi<DontCodeRepositoryModel> listRepositories(@HeaderParam("DbName") String dbName) {
        return repositoryService.listRepositories(dbName);
    }

    @GET
    @Path("/{repositoryName}")
    @Produces(MediaType.APPLICATION_JSON)
    @Blocking
    public Uni<Response> getRepository(String repositoryName, @HeaderParam("DbName") String dbName) {
        return repositoryService.getRepository(repositoryName, dbName);
    }

    @PUT
    @Path("/{repositoryName}")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<Response> upsertRepository(String repositoryName, @HeaderParam("DbName") String dbName, DontCodeRepositoryModel body) {
        return repositoryService.upsertRepository(repositoryName, body, dbName);
    }

    @DELETE
    @Path("/{repositoryName}")
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<Response> deleteRepository(String repositoryName, @HeaderParam("DbName") String dbName) {
        return repositoryService.deleteRepository(repositoryName, dbName);
    }

    @POST
    @Path("/{repositoryName}/plugins")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<Response> addPlugin(String repositoryName, @HeaderParam("DbName") String dbName, DontCodePluginModel plugin) {
        return repositoryService.addPlugin(repositoryName, plugin, dbName);
    }

    @PUT
    @Path("/{repositoryName}/plugins/{pluginId}")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<Response> updatePlugin(String repositoryName, String pluginId, @HeaderParam("DbName") String dbName, DontCodePluginModel plugin) {
        return repositoryService.updatePlugin(repositoryName, pluginId, plugin, dbName);
    }

    @DELETE
    @Path("/{repositoryName}/plugins/{pluginId}")
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<Response> removePlugin(String repositoryName, String pluginId, @HeaderParam("DbName") String dbName) {
        return repositoryService.removePlugin(repositoryName, pluginId, dbName);
    }
}
