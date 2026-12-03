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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.example.locsearch.dto.SearchResponse;
import com.example.locsearch.model.Message;
import com.example.locsearch.model.MessageFilter;
import com.example.locsearch.pagination.CursorCodec;
import com.example.locsearch.repository.MessageRepository;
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
    @Autowired
    CursorCodec cursorCodec;
    @Autowired
    MessageRepository repository;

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

    // ---- review fixes ----

    @Test
    void cursorFromBeforeARestartIsRejectedNotSilentlyEmpty() throws Exception {
        // A cursor sealed with this server's key but an earlier store generation (i.e. issued before a restart).
        String stale = cursorCodec.encode(repository.generation() + 1, 4000L, new MessageFilter(null, null, null));
        MvcResult r = api.rawSearch(Map.of("cursor", stale));
        assertError(r, 400, "invalid_cursor");
        assertThat(r.getResponse().getContentAsString()).contains("restarted");
    }

    @Test
    @DirtiesContext
    void olderUpdateCannotOverwriteNewerOne() throws Exception {
        api.ingest(withUpdatedAt(newMessage("api-test-5", "pb", "v1"), "2026-07-01T00:00:00.000Z"));
        assertThat(api.ingest(withUpdatedAt(newMessage("api-test-5", "pb", "newest"), "2026-12-01T00:00:00.000Z"))
                .getResponse().getStatus()).isEqualTo(200);

        assertError(api.ingest(withUpdatedAt(newMessage("api-test-5", "pb", "stale"), "2026-08-01T00:00:00.000Z")),
                409, "stale_update");
        SearchResponse page = api.search(Map.of("tenant", "pb", "module", "pgr", "locale", "en_IN"), 200, null);
        String text = page.items().stream().filter(m -> m.id().equals("api-test-5")).findFirst().orElseThrow().message();
        assertThat(text).isEqualTo("newest");
    }

    @Test
    @DirtiesContext
    void updateWithSameTimestampIsAcceptedAsAReplay() throws Exception {
        String body = newMessage("api-test-6", "pb", "same");
        api.ingest(body);
        assertThat(api.ingest(body).getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void updateBeforeStoredCreatedAtIsAClientError() throws Exception {
        // Preloaded msg-000001 was created 2026-07-29; an update stamped earlier is a 400, not a 500.
        Message m = TestData.messages(TestData.MESSAGES).getFirst();
        String body = api.toJson(new Message(m.id(), m.tenant(), m.locale(), m.module(), m.code(), "x",
                "2020-01-01T00:00:00.000Z", "2020-01-02T00:00:00.000Z"));
        assertError(api.ingest(body), 400, "validation_failed");
    }

    @ParameterizedTest
    @ValueSource(strings = {" pb", "pb ", " pb "})
    void keyFieldsWithSurroundingWhitespaceAreRejected(String tenant) throws Exception {
        MvcResult r = api.ingest(newMessage("api-test-ws", tenant, "x"));
        assertError(r, 400, "validation_failed");
        assertThat(r.getResponse().getContentAsString()).contains("tenant");
    }

    @Test
    void repeatedFilterParameterIsRejectedNotSilentlyEmpty() throws Exception {
        MockHttpServletRequestBuilder req = org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/api/messages").queryParam("tenant", "pb", "mz");
        assertError(mvc.perform(req).andReturn(), 400, "invalid_parameter");
    }

    @Test
    @DirtiesContext
    void timestampsAreStoredInOneCanonicalUtcForm() throws Exception {
        MvcResult r = api.ingest(newMessage("api-test-7", "pb", "tz")
                .replace("\"created_at\":\"2026-07-01T00:00:00.000Z\"", "\"created_at\":\"2026-07-01T05:30:00+05:30\"")
                .replace("\"updated_at\":\"2026-07-01T00:00:00.000Z\"", "\"updated_at\":\"2026-07-01T00:00:00Z\""));
        assertThat(r.getResponse().getStatus()).isEqualTo(201);
        JsonNode node = json.readTree(r.getResponse().getContentAsString());
        assertThat(node.get("created_at").asString()).isEqualTo("2026-07-01T00:00:00.000Z");
        assertThat(node.get("updated_at").asString()).isEqualTo("2026-07-01T00:00:00.000Z");
    }

    private static String withUpdatedAt(String body, String updatedAt) {
        return body.replace("\"updated_at\":\"2026-07-01T00:00:00.000Z\"", "\"updated_at\":\"" + updatedAt + "\"");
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
