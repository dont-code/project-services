package net.dontcode.prj;

import io.quarkus.mongodb.MongoClientName;
import io.quarkus.mongodb.reactive.ReactiveMongoClient;
import io.quarkus.mongodb.reactive.ReactiveMongoCollection;
import io.quarkus.test.common.http.TestHTTPEndpoint;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.apache.http.HttpStatus;
import org.bson.Document;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Date;
import java.util.concurrent.atomic.AtomicReference;

import static io.restassured.RestAssured.given;

@QuarkusTest
@TestHTTPEndpoint(ProjectResource.class)
public class ProjectResourceTest{

    @Inject
    @MongoClientName("projects")
    ReactiveMongoClient mongoClient;

    @Test
    public void testList () {
        Document doc = new Document();
        AtomicReference<Throwable> error = new AtomicReference<>();

        doc.append("name","TestProject1").append("creation", new Date());
        removeProjects();
        getProjects().insertOne(doc).onFailure().invoke(throwable -> {
            error.set(throwable);
        }).await().atMost(Duration.ofSeconds(10));

        Throwable isError = error.get();
        String errorMessage=(isError!=null)? isError.getMessage() : "";

        Assertions.assertNull(isError, "Error writing test data to Mongo "+errorMessage);
        given().accept(ContentType.JSON).when().get().then().statusCode(HttpStatus.SC_OK)
                .body("name", Matchers.hasItem("TestProject1") );
    }

    @Test
    public void testCreateAndRead () {

        removeProjects();
        Document created = given().contentType(ContentType.JSON).accept(ContentType.JSON).body("{" +
                "\"name\":\"PrjCreated1\"," +
                "\"creation\":\"2021-03-04\"" +
                "}").when().post().then().statusCode(HttpStatus.SC_OK)
                .body("_id", Matchers.notNullValue() )
                .body("version", Matchers.is(1))
                .body("active", Matchers.is(true))
                .body("projectId", Matchers.notNullValue() )
                .and().extract().as(Document.class);


        given().accept(ContentType.JSON).when().get("/{prjName}","PrjCreated1").then().statusCode(HttpStatus.SC_OK)
                .body("name", Matchers.is("PrjCreated1"))
                .body("version", Matchers.is(1))
                .body("_id", Matchers.equalTo(created.getString("_id")));
    }

    @Test
    public void testNotFound () {
        removeProjects();
        given().accept(ContentType.JSON).when().get("/{prjName}","NonExistingProject").then().statusCode(HttpStatus.SC_NOT_FOUND);
        given().accept(ContentType.JSON).when().get("/{prjName}/versions","NonExistingProject").then().statusCode(HttpStatus.SC_NOT_FOUND);
    }

    @Test
    public void testCompleteFlow () {

        removeProjects();
        Document created = given().contentType(ContentType.JSON).accept(ContentType.JSON).body("{" +
                "\"name\":\"PrjCreated2\"," +
                "\"creation\":\"2021-05-05\"" +
                "}").when().post().then().statusCode(HttpStatus.SC_OK)
                .body("_id", Matchers.notNullValue() )
                .and().extract().as(Document.class);

        given().accept(ContentType.JSON).when().get("/{prjName}","PrjCreated2").then().statusCode(HttpStatus.SC_OK)
                .body("name", Matchers.is("PrjCreated2"));

        Document updated = given().contentType(ContentType.JSON).accept(ContentType.JSON).body("{" +
                "\"_id\":\""+created.getString("_id")+"\","+
                "\"name\":\"PrjUpdated2\"," +
                "\"creation\":\"2021-06-07\"" +
                "}").when().put("/{prjName}","PrjCreated2").then().statusCode(HttpStatus.SC_OK)
                .body("_id", Matchers.notNullValue() )
                .body("version", Matchers.is(2))
                .body("active", Matchers.is(true))
                .and().extract().as(Document.class);
        // Updating a project creates a new active version instead of replacing it.
        Assertions.assertNotEquals(created.getString("_id"), updated.getString("_id"));
        Assertions.assertEquals(created.getString("projectId"), updated.getString("projectId"));
        Assertions.assertEquals("PrjUpdated2", updated.get("name"));

        // By default the active (latest) version is returned.
        given().accept(ContentType.JSON).when().get("/{prjName}","PrjUpdated2").then().statusCode(HttpStatus.SC_OK)
                .body("name", Matchers.is("PrjUpdated2"))
                .body("version", Matchers.is(2))
                .body("_id", Matchers.equalTo(updated.getString("_id")));

        // The previous name does not resolve to an active version anymore.
        given().accept(ContentType.JSON).when().get("/{prjName}","PrjCreated2").then().statusCode(HttpStatus.SC_NOT_FOUND);

        // All versions are still available, newest first, with a single active one.
        given().accept(ContentType.JSON).when().get("/{prjName}/versions","PrjUpdated2").then().statusCode(HttpStatus.SC_OK)
                .body("size()", Matchers.is(2))
                .body("[0].version", Matchers.is(2))
                .body("[0].active", Matchers.is(true))
                .body("[0].name", Matchers.is("PrjUpdated2"))
                .body("[1].version", Matchers.is(1))
                .body("[1].active", Matchers.is(false))
                .body("[1].name", Matchers.is("PrjCreated2"))
                .body("[1]._id", Matchers.equalTo(created.getString("_id")))
                .body("[1].creation", Matchers.is("2021-05-05"));

        given().accept(ContentType.JSON).when().delete("/{prjName}","PrjUpdated2").then().statusCode(HttpStatus.SC_OK);

        given().accept(ContentType.JSON).when().get("/{prjName}","PrjUpdated2").then().statusCode(HttpStatus.SC_NOT_FOUND);
        given().accept(ContentType.JSON).when().get("/{prjName}/versions","PrjUpdated2").then().statusCode(HttpStatus.SC_NOT_FOUND);
    }

    @Test
    public void testListReturnsOnlyActiveVersions () {

        removeProjects();
        given().contentType(ContentType.JSON).accept(ContentType.JSON).body("{" +
                "\"name\":\"PrjListed1\"," +
                "\"creation\":\"2021-07-07\"" +
                "}").when().post().then().statusCode(HttpStatus.SC_OK);

        Document created = given().accept(ContentType.JSON).when().get("/{prjName}","PrjListed1").then()
                .statusCode(HttpStatus.SC_OK).and().extract().as(Document.class);

        for (int version = 2; version <= 3; version++) {
            given().contentType(ContentType.JSON).accept(ContentType.JSON).body("{" +
                    "\"_id\":\""+created.getString("_id")+"\","+
                    "\"name\":\"PrjListed1\"," +
                    "\"creation\":\"2021-07-0"+version+"\"" +
                    "}").when().put("/{prjName}","PrjListed1").then().statusCode(HttpStatus.SC_OK)
                    .body("version", Matchers.is(version));
        }

        given().accept(ContentType.JSON).when().get().then().statusCode(HttpStatus.SC_OK)
                .body("name", Matchers.hasItem("PrjListed1"))
                .body("size()", Matchers.is(1))
                .body("[0].version", Matchers.is(3));

        given().accept(ContentType.JSON).when().get("/{prjName}/versions","PrjListed1").then()
                .statusCode(HttpStatus.SC_OK)
                .body("size()", Matchers.is(3))
                .body("version", Matchers.contains(3, 2, 1))
                .body("active", Matchers.contains(true, false, false));
    }

    @Test
    public void testActivateVersion () {

        removeProjects();
        given().contentType(ContentType.JSON).accept(ContentType.JSON).body("{" +
                "\"name\":\"PrjActivate\"," +
                "\"creation\":\"2021-10-01\"" +
                "}").when().post().then().statusCode(HttpStatus.SC_OK);

        Document created = given().accept(ContentType.JSON).when().get("/{prjName}","PrjActivate").then()
                .statusCode(HttpStatus.SC_OK).and().extract().as(Document.class);

        given().contentType(ContentType.JSON).accept(ContentType.JSON).body("{" +
                "\"_id\":\""+created.getString("_id")+"\","+
                "\"name\":\"PrjActivateRenamed\"," +
                "\"creation\":\"2021-10-02\"" +
                "}").when().put("/{prjName}","PrjActivate").then().statusCode(HttpStatus.SC_OK)
                .body("version", Matchers.is(2));

        // Activate version 1 (which had the original name).
        given().accept(ContentType.JSON).when().put("/{prjName}/versions/{version}/activate", "PrjActivateRenamed", 1)
                .then().statusCode(HttpStatus.SC_OK)
                .body("version", Matchers.is(1))
                .body("active", Matchers.is(true))
                .body("name", Matchers.is("PrjActivate"))
                .body("_id", Matchers.equalTo(created.getString("_id")))
                .body("projectId", Matchers.equalTo(created.getString("projectId")));

        // The activated version is now the one returned by default (under its own name).
        given().accept(ContentType.JSON).when().get("/{prjName}","PrjActivate").then().statusCode(HttpStatus.SC_OK)
                .body("version", Matchers.is(1))
                .body("active", Matchers.is(true));
        given().accept(ContentType.JSON).when().get("/{prjName}","PrjActivateRenamed").then().statusCode(HttpStatus.SC_NOT_FOUND);

        // Version list reflects the new active flag.
        given().accept(ContentType.JSON).when().get("/{prjName}/versions","PrjActivate").then()
                .statusCode(HttpStatus.SC_OK)
                .body("size()", Matchers.is(2))
                .body("version", Matchers.contains(2, 1))
                .body("active", Matchers.contains(false, true));

        // Activating a non-existing version returns 404 and does not change state.
        given().accept(ContentType.JSON).when().put("/{prjName}/versions/{version}/activate", "PrjActivate", 99)
                .then().statusCode(HttpStatus.SC_NOT_FOUND);
        given().accept(ContentType.JSON).when().get("/{prjName}","PrjActivate").then().statusCode(HttpStatus.SC_OK)
                .body("version", Matchers.is(1));

        // Unknown project -> 404.
        given().accept(ContentType.JSON).when().put("/{prjName}/versions/{version}/activate", "NoSuchProject", 1)
                .then().statusCode(HttpStatus.SC_NOT_FOUND);
    }

    @Test
    public void testLegacyProjectWithoutVersionFieldsIsActive () {

        removeProjects();
        Document legacy = new Document();
        legacy.append("name", "LegacyPrj").append("creation", "2021-08-08");
        getProjects().insertOne(legacy).await().atMost(Duration.ofSeconds(10));

        given().accept(ContentType.JSON).when().get("/{prjName}","LegacyPrj").then().statusCode(HttpStatus.SC_OK)
                .body("name", Matchers.is("LegacyPrj"))
                .body("version", Matchers.is(1))
                .body("active", Matchers.is(true));

        // The first update migrates the legacy document into a versioned project.
        given().contentType(ContentType.JSON).accept(ContentType.JSON).body("{" +
                "\"name\":\"LegacyPrj\"," +
                "\"creation\":\"2021-09-09\"" +
                "}").when().put("/{prjName}","LegacyPrj").then().statusCode(HttpStatus.SC_OK)
                .body("version", Matchers.is(2))
                .body("active", Matchers.is(true));

        given().accept(ContentType.JSON).when().get("/{prjName}/versions","LegacyPrj").then()
                .statusCode(HttpStatus.SC_OK)
                .body("size()", Matchers.is(2))
                .body("version", Matchers.contains(2, 1))
                .body("active", Matchers.contains(true, false));
    }

    protected ReactiveMongoCollection<Document> getProjects() {
        return mongoClient.getDatabase("unitTestProjectDb").getCollection("projects");
    }
    protected void removeProjects() {
        if( mongoClient.getDatabase("unitTestProjectDb").listCollectionNames().collect().asList().await().indefinitely().contains("projects"))
            mongoClient.getDatabase("unitTestProjectDb").getCollection("projects").drop().await().indefinitely();
    }

}
