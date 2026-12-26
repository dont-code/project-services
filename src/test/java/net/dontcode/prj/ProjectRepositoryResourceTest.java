package net.dontcode.prj;

import io.quarkus.test.common.http.TestHTTPEndpoint;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import org.apache.http.HttpStatus;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;

@QuarkusTest
@TestHTTPEndpoint(ProjectRepositoryResource.class)
public class ProjectRepositoryResourceTest {

    @Test
    public void testHostCanReadRepositoryFromProjectApiPath() {
        String name = "HostAliasPrj";
        given().contentType(ContentType.JSON).accept(ContentType.JSON).body("" +
                        "{\"name\":\""+name+"\",\"projectApiUrl\":\"/api/project\",\"plugins\":[{\"id\":\"Web\"}]}")
                .when().put("/"+name).then().statusCode(HttpStatus.SC_OK);
        try {
            given().accept(ContentType.JSON).when().get("/"+name).then().statusCode(HttpStatus.SC_OK)
                    .body("name", Matchers.is(name))
                    .body("plugins[0].id", Matchers.is("Web"));
        } finally {
            given().accept(ContentType.JSON).when().delete("/"+name).then().statusCode(HttpStatus.SC_OK);
        }
    }
}
