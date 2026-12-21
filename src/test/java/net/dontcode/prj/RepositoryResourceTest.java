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
import java.util.List;

import static io.restassured.RestAssured.given;

@QuarkusTest
@TestHTTPEndpoint(RepositoryResource.class)
public class RepositoryResourceTest {

    @Inject
    @MongoClientName("projects")
    ReactiveMongoClient mongoClient;

    @Test
    public void testRepositoryAndPluginCrud() {
        removeRepositories();

        Document repo = given().contentType(ContentType.JSON).accept(ContentType.JSON).body("" +
                "{\"$schema\":\"https://dont-code.net/schemas/v1/repository-schema.json\"," +
                "\"name\":\"Default Repository\",\"description\":\"config\"," +
                "\"projectApiUrl\":\"../../api/project\",\"plugins\":[{\"id\":\"Web\",\"display-name\":\"Web plugin\"}]}")
                .when().put("/default").then().statusCode(HttpStatus.SC_OK)
                .body("name", Matchers.is("Default Repository"))
                .body("plugins[0].id", Matchers.is("Web"))
                .body("plugins[0].'display-name'", Matchers.is("Web plugin"))
                .and().extract().as(Document.class);
        Assertions.assertNotNull(repo.get("_id"));

        given().accept(ContentType.JSON).when().get("/default").then().statusCode(HttpStatus.SC_OK)
                .body("name", Matchers.is("Default Repository"))
                .body("plugins.size()", Matchers.is(1));

        // Add a plugin
        given().contentType(ContentType.JSON).accept(ContentType.JSON)
                .body("{\"id\":\"Agenda\",\"display-name\":\"Agenda plugin\"}")
                .when().post("/default/plugins").then().statusCode(HttpStatus.SC_OK)
                .body("plugins.id", Matchers.hasItems("Web", "Agenda"));

        // Update a plugin
        given().contentType(ContentType.JSON).accept(ContentType.JSON)
                .body("{\"display-name\":\"Updated Web\"}")
                .when().put("/default/plugins/Web").then().statusCode(HttpStatus.SC_OK)
                .body("plugins.find { it.id == 'Web' }.'display-name'", Matchers.is("Updated Web"));

        // Remove a plugin
        given().accept(ContentType.JSON).when().delete("/default/plugins/Agenda").then().statusCode(HttpStatus.SC_OK)
                .body("plugins.id", Matchers.contains("Web"));

        // Not found / conflict
        given().accept(ContentType.JSON).when().get("/unknown").then().statusCode(HttpStatus.SC_NOT_FOUND);
        given().contentType(ContentType.JSON).accept(ContentType.JSON)
                .body("{\"id\":\"Web\"}").when().post("/default/plugins").then().statusCode(HttpStatus.SC_CONFLICT);
        given().contentType(ContentType.JSON).accept(ContentType.JSON)
                .body("{\"display-name\":\"Missing\"}")
                .when().put("/default/plugins/Missing").then().statusCode(HttpStatus.SC_NOT_FOUND);
        given().accept(ContentType.JSON).when().delete("/default/plugins/Missing").then().statusCode(HttpStatus.SC_NOT_FOUND);

        // Delete repository
        given().accept(ContentType.JSON).when().delete("/default").then().statusCode(HttpStatus.SC_OK);
        given().accept(ContentType.JSON).when().get("/default").then().statusCode(HttpStatus.SC_NOT_FOUND);
    }

    protected ReactiveMongoCollection<Document> getRepositories() {
        return mongoClient.getDatabase("unitTestProjectDb").getCollection("repositories");
    }

    protected void removeRepositories() {
        if (mongoClient.getDatabase("unitTestProjectDb").listCollectionNames().collect().asList().await()
                .atMost(Duration.ofSeconds(10)).contains("repositories")) {
            getRepositories().drop().await().atMost(Duration.ofSeconds(10));
        }
    }
}
