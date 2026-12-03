package com.example.locsearch.bootstrap;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

import com.example.locsearch.config.AppProperties;
import com.example.locsearch.model.Message;
import com.example.locsearch.repository.MessageRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

/**
 * Loads messages.jsonl at startup. Rows are inserted in (created_at, id) order, so the initial
 * seq order is chronological with a deterministic tiebreak for rows sharing a created_at.
 *
 * <p>Runs during bean initialization (not as an ApplicationRunner) so loading completes before the
 * web server starts accepting requests.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataLoader implements InitializingBean {

    private final MessageRepository repository;
    private final JsonMapper json;
    private final AppProperties props;

    @Override
    public void afterPropertiesSet() throws IOException {
        Path dataFile = Path.of(props.dataFile());
        List<Message> rows = new ArrayList<>();
        try (BufferedReader reader = Files.newBufferedReader(dataFile, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isBlank()) {
                    rows.add(json.readValue(line, Message.class));
                }
            }
        }
        rows.sort(Comparator.comparing((Message m) -> Instant.parse(m.createdAt())).thenComparing(Message::id));
        rows.forEach(repository::upsert);
        log.info("Loaded {} messages from {}", repository.count(), dataFile.toAbsolutePath().normalize());
    }
}
