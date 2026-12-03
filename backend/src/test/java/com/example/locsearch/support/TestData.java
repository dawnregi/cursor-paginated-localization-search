package com.example.locsearch.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

import com.example.locsearch.model.Message;
import com.example.locsearch.model.MessageFilter;

import tools.jackson.databind.json.JsonMapper;

/** Reads the real files from data/ so tests run against the dataset the reviewer uses. */
public final class TestData {

    public static final Path MESSAGES = Path.of("../data/messages.jsonl");
    public static final Path INSERTS = Path.of("../data/mid-iteration-inserts.jsonl");

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private TestData() {
    }

    /** Raw JSON lines, exactly as a client would POST them. */
    public static List<String> lines(Path file) {
        try {
            return Files.readAllLines(file).stream().filter(l -> !l.isBlank()).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static List<Message> messages(Path file) {
        return lines(file).stream().map(l -> JSON.readValue(l, Message.class)).toList();
    }

    /** Brute-force expected result: every preloaded row matching the filter, in initial (created_at, id) order. */
    public static List<String> expectedPreloadedIds(MessageFilter filter) {
        return messages(MESSAGES).stream()
                .filter(filter::matches)
                .sorted(Comparator.comparing((Message m) -> Instant.parse(m.createdAt())).thenComparing(Message::id))
                .map(Message::id)
                .toList();
    }

    public static Instant maxPreloadedCreatedAt() {
        return messages(MESSAGES).stream().map(m -> Instant.parse(m.createdAt())).max(Comparator.naturalOrder())
                .orElseThrow();
    }
}
