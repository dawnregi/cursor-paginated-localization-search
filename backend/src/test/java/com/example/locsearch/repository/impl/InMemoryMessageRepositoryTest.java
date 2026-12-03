package com.example.locsearch.repository.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.example.locsearch.exception.ImmutableFieldException;
import com.example.locsearch.exception.StaleUpdateException;
import com.example.locsearch.model.Message;
import com.example.locsearch.model.MessageFilter;
import com.example.locsearch.model.Page;

class InMemoryMessageRepositoryTest {

    private static final MessageFilter ALL = new MessageFilter(null, null, null);
    private InMemoryMessageRepository repo;

    @BeforeEach
    void setUp() {
        repo = new InMemoryMessageRepository();
        // Three rows share a created_at (like the bulk imports in the dataset).
        repo.upsert(msg("a", "pb", "2026-06-01T00:00:00.000Z"));
        repo.upsert(msg("b", "mz", "2026-06-01T00:00:00.000Z"));
        repo.upsert(msg("c", "pb", "2026-06-01T00:00:00.000Z"));
        repo.upsert(msg("d", "pb", "2026-06-02T00:00:00.000Z"));
    }

    @Test
    void pagesInInsertionOrderAcrossTiesWithoutGapsOrRepeats() {
        assertThat(collectAll(ALL, 1)).containsExactly("a", "b", "c", "d");
        assertThat(collectAll(ALL, 2)).containsExactly("a", "b", "c", "d");
        assertThat(collectAll(new MessageFilter("pb", null, null), 1)).containsExactly("a", "c", "d");
    }

    @Test
    void lastPageHasNoNextKey_evenWhenItIsExactlyFull() {
        Page p = repo.findPage(ALL, 0, 4);
        assertThat(p.items()).hasSize(4);
        assertThat(p.lastSeq()).isNull();
    }

    @Test
    void newRowGoesAfterEveryExistingRow_evenIfBackdated() {
        repo.upsert(msg("old", "pb", "2020-01-01T00:00:00.000Z"));
        assertThat(collectAll(ALL, 10)).containsExactly("a", "b", "c", "d", "old");
    }

    @Test
    void updateKeepsPositionAndCreatedAt() {
        var result = repo.upsert(new Message("b", "mz", "en_IN", "pgr", "CODE_b", "edited",
                "2099-01-01T00:00:00.000Z", "2026-12-01T00:00:00.000Z"));
        assertThat(result.created()).isFalse();
        assertThat(result.message().createdAt()).isEqualTo("2026-06-01T00:00:00.000Z");
        assertThat(collectAll(ALL, 10)).containsExactly("a", "b", "c", "d");
        assertThat(repo.findPage(ALL, 0, 10).items().get(1).message()).isEqualTo("edited");
    }

    @Test
    void updateCannotChangeFilterFields() {
        assertThatThrownBy(() -> repo.upsert(new Message("b", "pb", "en_IN", "pgr", "CODE_b", "x",
                "2026-06-01T00:00:00.000Z", "2026-12-01T00:00:00.000Z")))
                .isInstanceOf(ImmutableFieldException.class)
                .hasMessageContaining("tenant");
    }

    @Test
    void olderUpdateIsRejectedAndNewerTextKept() {
        repo.upsert(new Message("b", "mz", "en_IN", "pgr", "CODE_b", "newer",
                "2026-06-01T00:00:00.000Z", "2026-12-01T00:00:00.000Z"));
        assertThatThrownBy(() -> repo.upsert(new Message("b", "mz", "en_IN", "pgr", "CODE_b", "older",
                "2026-06-01T00:00:00.000Z", "2026-09-01T00:00:00.000Z")))
                .isInstanceOf(StaleUpdateException.class);
        assertThat(repo.findPage(ALL, 0, 10).items().get(1).message()).isEqualTo("newer");
    }

    @Test
    void eachStoreInstanceHasItsOwnGeneration() {
        assertThat(new InMemoryMessageRepository().generation()).isNotEqualTo(repo.generation());
    }

    @Test
    void facetsListDistinctValues() {
        assertThat(repo.facets().get("tenants")).containsExactly("mz", "pb");
    }

    private List<String> collectAll(MessageFilter filter, int limit) {
        List<String> ids = new ArrayList<>();
        long after = 0;
        while (true) {
            Page p = repo.findPage(filter, after, limit);
            p.items().forEach(m -> ids.add(m.id()));
            if (p.lastSeq() == null) {
                return ids;
            }
            after = p.lastSeq();
        }
    }

    private static Message msg(String id, String tenant, String createdAt) {
        return new Message(id, tenant, "en_IN", "pgr", "CODE_" + id, "text " + id, createdAt, createdAt);
    }
}
