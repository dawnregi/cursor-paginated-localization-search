package com.example.locsearch.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import com.example.locsearch.model.Message;
import com.example.locsearch.model.MessageFilter;
import com.example.locsearch.repository.MessageRepository;
import com.example.locsearch.support.ApiClient;
import com.example.locsearch.support.TestData;

import tools.jackson.databind.json.JsonMapper;

/**
 * Proves the stability guarantee stated in spec.md section 3, through the real HTTP API and the
 * real data files. Each test gets a fresh context (fresh 5,000 rows) because each one writes.
 */
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class PaginationStabilityTest {

    private static final Map<String, String> NO_FILTER = Map.of();

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;
    @Autowired
    MessageRepository repository;

    ApiClient api;
    List<String> insertLines;
    List<Message> inserts;

    @BeforeEach
    void setUp() {
        api = new ApiClient(mvc, json);
        insertLines = TestData.lines(TestData.INSERTS);
        inserts = TestData.messages(TestData.INSERTS);
    }

    /**
     * The required test. Spec 3.2: an insert made after iteration began is seen exactly once, at the end,
     * including the back-dated ones whose created_at falls inside the already-paged range.
     */
    @Test
    void rowsInsertedMidIteration_areSeenExactlyOnce_includingBackdatedOnes() throws Exception {
        Instant maxPreloaded = TestData.maxPreloadedCreatedAt();
        List<String> backdated = inserts.stream()
                .filter(m -> !Instant.parse(m.createdAt()).isAfter(maxPreloaded)).map(Message::id).toList();
        assertThat(backdated).as("the data file is meant to contain back-dated inserts").hasSize(25);

        List<Message> seen = api.iterate(NO_FILTER, 100, (pageNumber, page) -> {
            if (pageNumber == 1) {
                for (String line : insertLines) {
                    assertThat(api.ingest(line).getResponse().getStatus()).isEqualTo(201);
                }
            }
        });

        List<String> ids = ids(seen);
        assertNoDuplicates(ids);
        List<String> expected = new ArrayList<>(TestData.expectedPreloadedIds(new MessageFilter(null, null, null)));
        inserts.forEach(m -> expected.add(m.id()));
        assertThat(ids).as("every preloaded row once, in order, then every insert in ingest order")
                .containsExactlyElementsOf(expected);
        assertThat(ids).containsAll(backdated);
    }

    @Test
    void rowsInsertedMidIteration_withFilters_onlyMatchingInsertsAppear() throws Exception {
        Map<String, String> filters = Map.of("tenant", "ng");
        MessageFilter filter = new MessageFilter("ng", null, null);

        List<Message> seen = api.iterate(filters, 50, (pageNumber, page) -> {
            if (pageNumber == 3) {
                for (String line : insertLines) {
                    api.ingest(line);
                }
            }
        });

        List<String> expected = new ArrayList<>(TestData.expectedPreloadedIds(filter));
        inserts.stream().filter(filter::matches).forEach(m -> expected.add(m.id()));
        assertThat(expected).hasSizeGreaterThan(TestData.expectedPreloadedIds(filter).size());
        assertNoDuplicates(ids(seen));
        assertThat(ids(seen)).containsExactlyElementsOf(expected);
    }

    @Test
    void rowsInsertedBetweenEveryPage_areAllSeenOnce() throws Exception {
        Iterator<String> pending = insertLines.iterator();

        List<Message> seen = api.iterate(NO_FILTER, 200, (pageNumber, page) -> {
            for (int i = 0; i < 3 && pending.hasNext(); i++) {
                api.ingest(pending.next());
            }
        });

        assertThat(pending.hasNext()).as("all inserts were pushed before the last page").isFalse();
        List<String> ids = ids(seen);
        assertNoDuplicates(ids);
        assertThat(ids).hasSize(5000 + inserts.size());
        assertThat(ids).containsAll(ids(inserts));
    }

    @Test
    void rowInsertedAfterTheLastPage_isNotPartOfThatIteration() throws Exception {
        List<Message> seen = api.iterate(NO_FILTER, 200, (n, p) -> { });
        api.ingest(insertLines.get(0));

        assertThat(ids(seen)).hasSize(5000).doesNotContain(inserts.get(0).id());
    }

    /**
     * Spec 3.3: an update neither duplicates nor removes a row. A row already returned keeps the old text
     * in this iteration; a row still ahead of the cursor is returned once, with the new text.
     */
    @Test
    void rowsUpdatedMidIteration_neverAppearTwiceOrVanish() throws Exception {
        List<String> expected = TestData.expectedPreloadedIds(new MessageFilter(null, null, null));
        Map<String, Message> byId = new java.util.HashMap<>();
        TestData.messages(TestData.MESSAGES).forEach(m -> byId.put(m.id(), m));
        String behindId = expected.get(10);    // on page 1
        String aheadId = expected.get(4000);   // on page 41

        List<Message> seen = api.iterate(NO_FILTER, 100, (pageNumber, page) -> {
            if (pageNumber == 1) {
                assertThat(api.ingest(api.toJson(edit(byId.get(behindId), "edited behind")))
                        .getResponse().getStatus()).isEqualTo(200);
                assertThat(api.ingest(api.toJson(edit(byId.get(aheadId), "edited ahead")))
                        .getResponse().getStatus()).isEqualTo(200);
            }
        });

        assertNoDuplicates(ids(seen));
        assertThat(ids(seen)).containsExactlyElementsOf(expected);
        assertThat(find(seen, behindId).message()).isEqualTo(byId.get(behindId).message());
        assertThat(find(seen, aheadId).message()).isEqualTo("edited ahead");
    }

    /** Concurrent writer while several pages are read: no duplicates, no preloaded row lost. */
    @Test
    void concurrentInserts_neverCauseDuplicatesOrLostRows() throws Exception {
        AtomicBoolean done = new AtomicBoolean(false);
        Thread writer = new Thread(() -> {
            for (Message m : inserts) {
                if (done.get()) {
                    return;
                }
                repository.upsert(m);
                Thread.onSpinWait();
            }
        });
        writer.start();
        List<Message> seen = api.iterate(NO_FILTER, 25, (n, p) -> { });
        done.set(true);
        writer.join();

        List<String> ids = ids(seen);
        assertNoDuplicates(ids);
        assertThat(ids).containsAll(TestData.expectedPreloadedIds(new MessageFilter(null, null, null)));
        Set<String> insertIds = new HashSet<>(ids(inserts));
        assertThat(ids.stream().filter(id -> !id.startsWith("msg-0"))).allMatch(insertIds::contains);
    }

    private static Message edit(Message m, String text) {
        return new Message(m.id(), m.tenant(), m.locale(), m.module(), m.code(), text, m.createdAt(),
                "2026-12-01T00:00:00.000Z");
    }

    private static Message find(List<Message> list, String id) {
        return list.stream().filter(m -> m.id().equals(id)).findFirst().orElseThrow();
    }

    private static List<String> ids(List<Message> list) {
        return list.stream().map(Message::id).toList();
    }

    private static void assertNoDuplicates(List<String> ids) {
        assertThat(ids).as("no row may be returned twice in one iteration").doesNotHaveDuplicates();
    }
}
