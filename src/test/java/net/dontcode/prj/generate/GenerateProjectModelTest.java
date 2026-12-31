package net.dontcode.prj.generate;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import net.dontcode.core.project.DontCodeProjectModel;
import net.dontcode.core.project.DontCodeProjectWorkflowType;
import net.dontcode.core.project.DontCodeReportAggregateOperation;
import net.dontcode.core.project.DontCodeReportDisplayKind;
import net.dontcode.core.project.DontCodeReportFieldPart;
import net.dontcode.core.project.DontCodeReportGraphType;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Verifies that an AI generated report application can be decoded into the
 * shared project model and sent back to the dashboard without losing data.
 */
@QuarkusTest
public class GenerateProjectModelTest {

    @Inject
    ObjectMapper quarkusMapper;

    private static final String AI_RESPONSE = """
            {
              "response": "I created a donations application with a report by year.",
              "error": null,
              "model": {
                "name": "Donations",
                "description": "Track donations and view them by year",
                "template": false,
                "imgUrl": "https://dont-code.net/assets/images/apps/Dons.webp",
                "content": {
                  "creation": {
                    "name": "Donations",
                    "type": "application",
                    "sharing": { "with": "Dont-code users" },
                    "entities": [
                      { "name": "Donation", "fields": [
                        { "name": "amount", "type": "eur-amount" },
                        { "name": "donor", "type": "string" },
                        { "name": "date", "type": "date" }
                      ]}
                    ],
                    "reports": {
                      "donations-by-year": {
                        "title": "Donations by year",
                        "source": { "entity": "Donation", "type": "Donation" },
                        "filters": [{ "field": "donor", "operator": "contains", "value": "a" }],
                        "sortBy": [{ "field": "date", "fieldPart": "Year", "direction": "Ascending" }],
                        "groupBy": {
                          "field": "date",
                          "fieldPart": "Year",
                          "headerRows": true,
                          "aggregates": [
                            { "field": "amount", "operation": "Sum" },
                            { "field": "amount", "operation": "Count" }
                          ]
                        },
                        "sections": [
                          {
                            "title": "Donations per year",
                            "display": { "kind": "table", "columns": ["amount", "donor", "date"] }
                          },
                          {
                            "title": "Total per year",
                            "display": {
                              "kind": "graph", "type": "bar",
                              "xField": "date",
                              "yFields": [{ "field": "amount", "aggregate": "Sum", "label": "Total" }],
                              "xLabel": "Year", "yLabel": "Total amount"
                            }
                          }
                        ]
                      }
                    },
                    "workflows": {
                      "Donations by year": { "entity": "Donation", "workflow": "report", "report": "donations-by-year" }
                    }
                  }
                }
              }
            }""";

    @Test
    public void decodesAndSerializesGeneratedReportApplication() throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        GenerateProjectModel generated = mapper.readValue(AI_RESPONSE, GenerateProjectModel.class);

        assertNull(generated.error());
        assertNotNull(generated.response());
        DontCodeProjectModel model = generated.model();
        assertEquals("Donations", model.name());
        assertEquals(Boolean.FALSE, model.template());
        assertEquals("https://dont-code.net/assets/images/apps/Dons.webp", model.imgUrl());
        assertEquals("Dont-code users", model.content().creation().sharing().with());
        assertEquals(DontCodeProjectWorkflowType.Report,
                model.content().creation().workflows().get("Donations by year").workflow());
        assertEquals("donations-by-year",
                model.content().creation().workflows().get("Donations by year").report().name());

        var report = model.content().creation().reports().get("donations-by-year");
        assertEquals("Donations by year", report.title());
        assertEquals("Donation", report.source().entity());
        assertEquals("contains", report.filters().get(0).operator().getValue());
        assertEquals(DontCodeReportFieldPart.Year, report.sortBy().get(0).fieldPart());
        assertEquals(DontCodeReportFieldPart.Year, report.groupBy().groups().get(0).fieldPart());
        assertEquals(Boolean.TRUE, report.groupBy().groups().get(0).headerRows());
        assertEquals(DontCodeReportAggregateOperation.Sum,
                report.groupBy().groups().get(0).aggregates().get(0).operation());
        assertEquals(2, report.sections().size());
        assertEquals("amount", report.sections().get(0).display().columns().get(0).field());
        assertEquals(DontCodeReportDisplayKind.table, report.sections().get(0).display().kind());
        assertEquals(DontCodeReportDisplayKind.graph, report.sections().get(1).display().kind());
        assertEquals(DontCodeReportGraphType.bar, report.sections().get(1).display().type());

        // This is what GenerateProjectResource sends back over the WebSocket.
        String serialized = mapper.writeValueAsString(generated);
        assertFalse(serialized.contains(":null"));
        GenerateProjectModel roundTrip = mapper.readValue(serialized, GenerateProjectModel.class);
        assertEquals("https://dont-code.net/assets/images/apps/Dons.webp", roundTrip.model().imgUrl());
        assertEquals(Boolean.FALSE, roundTrip.model().template());
        assertEquals("donations-by-year",
                roundTrip.model().content().creation().workflows().get("Donations by year").report().name());
        assertEquals(DontCodeReportFieldPart.Year,
                roundTrip.model().content().creation().reports().get("donations-by-year")
                        .groupBy().groups().get(0).fieldPart());
        assertEquals(2, roundTrip.model().content().creation().reports()
                .get("donations-by-year").sections().size());

        // Quarkus' configured ObjectMapper (used by LangChain4j) must decode it too.
        GenerateProjectModel viaQuarkus = quarkusMapper.readValue(AI_RESPONSE, GenerateProjectModel.class);
        assertEquals("Donations by year",
                viaQuarkus.model().content().creation().reports().get("donations-by-year").title());
        assertEquals("amount", viaQuarkus.model().content().creation().reports()
                .get("donations-by-year").sections().get(0).display().columns().get(0).field());
    }
}
