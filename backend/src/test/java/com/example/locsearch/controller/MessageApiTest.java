package com.example.locsearch.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.example.locsearch.dto.SearchResponse;
import com.example.locsearch.model.Message;
import com.example.locsearch.model.MessageFilter;
import com.example.locsearch.support.ApiClient;
import com.example.locsearch.support.TestData;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** API contract: filters, limits, cursor errors, ingest validation. */
@SpringBootTest
@AutoConfigureMockMvc
class MessageApiTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;

    ApiClient api;

    @BeforeEach
    void setUp() {
        api = new ApiClient(mvc, json);
    }

    // ---- search: correctness against a brute-force filter over the file ----

    @ParameterizedTest(name = "tenant={0} locale={1} module={2}")
    @CsvSource(nullValues = "-", value = {
            "-, -, -",
            "pb, -, -",
            "-, fr_MZ, -",
            "-, -, pgr",
            "mz, pt_MZ, -",
            "ng, hi_IN, billing",
            "xx, -, -"})
    void fullIterationEqualsBruteForce(String tenant, String locale, String module) throws Exception {
        Map<String, String> params = new HashMap<>();
        if (tenant != null) params.put("tenant", tenant);
        if (locale != null) params.put("locale", locale);
        if (module != null) params.put("module", module);

        List<Message> seen = api.iterate(params, 37, (n, p) -> { });

        List<String> expected = TestData.expectedPreloadedIds(new MessageFilter(tenant, locale, module));
        assertThat(seen.stream().map(Message::id).toList()).containsExactlyElementsOf(expected);
    }

    @Test
    void defaultsToFiftyAndReportsLastPageWithNullCursor() throws Exception {
        MvcResult r = api.rawSearch(Map.of());
        SearchResponse first = json.readValue(r.getResponse().getContentAsString(), SearchResponse.class);
        assertThat(first.items()).hasSize(50);
        assertThat(first.limit()).isEqualTo(50);
        assertThat(first.nextCursor()).isNotBlank();

        SearchResponse only = api.search(Map.of("tenant", "ng", "locale", "hi_IN", "module", "billing"), 200, null);
        assertThat(only.nextCursor()).isNull();
        assertThat(api.rawSearch(Map.of("tenant", "nobody")).getResponse().getContentAsString())
                .contains("\"next_cursor\":null");
    }

    @Test
    void acceptsMaxLimit() throws Exception {
        assertThat(api.search(Map.of(), 200, null).items()).hasSize(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "201", "100000"})
    void rejectsOutOfRangeLimit(String limit) throws Exception {
        assertError(api.rawSearch(Map.of("limit", limit)), 400, "invalid_limit");
    }

    @Test
    void rejectsNonNumericLimit() throws Exception {
        assertError(api.rawSearch(Map.of("limit", "abc")), 400, "invalid_parameter");
    }

    @ParameterizedTest
    @ValueSource(strings = {"offset", "page", "skip"})
    void rejectsOffsetStyleParameters(String param) throws Exception {
        assertError(api.rawSearch(Map.of(param, "10")), 400, "unsupported_parameter");
    }

    // ---- cursor errors through HTTP: always a clean 400 JSON, never a 500 or a page ----

    @Test
    void tamperedCursorIsRejectedCleanly() throws Exception {
        String cursor = api.search(Map.of(), 10, null).nextCursor();
        char c = cursor.charAt(5);
        String tampered = cursor.substring(0, 5) + (c == 'A' ? 'B' : 'A') + cursor.substring(6);
        assertError(api.rawSearch(Map.of("cursor", tampered, "limit", "10")), 400, "invalid_cursor");
    }

    @ParameterizedTest
    @ValueSource(strings = {"garbage", "%%%", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", " "})
    void malformedCursorIsRejectedCleanly(String cursor) throws Exception {
        assertError(api.rawSearch(Map.of("cursor", cursor)), 400, "invalid_cursor");
    }

    @Test
    void emptyCursorMeansFirstPage() throws Exception {
        SearchResponse viaEmpty = json.readValue(
                api.rawSearch(Map.of("cursor", "", "limit", "5")).getResponse().getContentAsString(), SearchResponse.class);
        assertThat(viaEmpty.items()).isEqualTo(api.search(Map.of(), 5, null).items());
    }

    @Test
    void cursorCannotBeReusedWithDifferentFilters() throws Exception {
        String cursor = api.search(Map.of("tenant", "pb"), 10, null).nextCursor();
        assertError(api.rawSearch(Map.of("tenant", "mz", "cursor", cursor)), 400, "invalid_cursor");
    }

    @Test
    void cursorMayBeUsedWithADifferentPageSize() throws Exception {
        SearchResponse first = api.search(Map.of(), 10, null);
        SearchResponse second = api.search(Map.of(), 25, first.nextCursor());
        assertThat(second.items()).hasSize(25);
        assertThat(second.items().getFirst().id()).isNotEqualTo(first.items().getLast().id());
    }

    // ---- ingest ----

    @Test
    @DirtiesContext
    void ingestCreatesThenUpdates() throws Exception {
        String body = newMessage("api-test-1", "pb", "hello");
        assertThat(api.ingest(body).getResponse().getStatus()).isEqualTo(201);

        MvcResult update = api.ingest(newMessage("api-test-1", "pb", "hello again")
                .replace("\"updated_at\":\"2026-07-01T00:00:00.000Z\"", "\"updated_at\":\"2026-12-01T00:00:00.000Z\""));
        assertThat(update.getResponse().getStatus()).isEqualTo(200);
        JsonNode node = json.readTree(update.getResponse().getContentAsString());
        assertThat(node.get("message").asString()).isEqualTo("hello again");
        assertThat(node.get("created_at").asString()).isEqualTo("2026-07-01T00:00:00.000Z");
    }

    @Test
    @DirtiesContext
    void ingestRejectsChangingTenant() throws Exception {
        api.ingest(newMessage("api-test-2", "pb", "x"));
        assertError(api.ingest(newMessage("api-test-2", "mz", "x")), 409, "immutable_field");
    }

    @Test
    void ingestRejectsMissingFields() throws Exception {
        MvcResult r = api.ingest("{\"id\":\"x\"}");
        assertError(r, 400, "validation_failed");
        assertThat(r.getResponse().getContentAsString()).contains("tenant").contains("message");
    }

    @Test
    void ingestRejectsMalformedJson() throws Exception {
        assertError(api.ingest("{not json"), 400, "malformed_json");
    }

    @Test
    void ingestRejectsBadTimestamps() throws Exception {
        assertError(api.ingest(newMessage("api-test-3", "pb", "x").replace("2026-07-01T00:00:00.000Z\",\"updated",
                "yesterday\",\"updated")), 400, "validation_failed");
        assertError(api.ingest(newMessage("api-test-4", "pb", "x")
                .replace("\"updated_at\":\"2026-07-01T00:00:00.000Z\"", "\"updated_at\":\"2020-01-01T00:00:00.000Z\"")),
                400, "validation_failed");
    }

    @Test
    void ingestRequiresJsonContentType() throws Exception {
        MvcResult r = mvc.perform(post("/api/messages").contentType(MediaType.TEXT_PLAIN).content("x")).andReturn();
        assertError(r, 415, "unsupported_media_type");
    }

    @Test
    void facetsListAllValues() throws Exception {
        String body = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/facets"))
                .andReturn().getResponse().getContentAsString();
        JsonNode node = json.readTree(body);
        assertThat(node.get("tenants")).hasSize(4);
        assertThat(node.get("locales")).hasSize(4);
        assertThat(node.get("modules")).hasSize(8);
    }

    private static String newMessage(String id, String tenant, String text) {
        return "{\"id\":\"" + id + "\",\"tenant\":\"" + tenant + "\",\"locale\":\"en_IN\",\"module\":\"pgr\","
                + "\"code\":\"TEST_CODE\",\"message\":\"" + text + "\","
                + "\"created_at\":\"2026-07-01T00:00:00.000Z\",\"updated_at\":\"2026-07-01T00:00:00.000Z\"}";
    }

    private void assertError(MvcResult r, int status, String code) throws Exception {
        assertThat(r.getResponse().getStatus()).as(r.getResponse().getContentAsString()).isEqualTo(status);
        assertThat(r.getResponse().getContentType()).startsWith("application/json");
        assertThat(json.readTree(r.getResponse().getContentAsString()).get("error").asString()).isEqualTo(code);
    }
}
