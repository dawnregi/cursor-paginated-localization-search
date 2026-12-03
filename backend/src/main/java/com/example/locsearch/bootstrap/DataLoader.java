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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

import com.example.locsearch.config.AppProperties;
import com.example.locsearch.model.Message;
import com.example.locsearch.repository.MessageRepository;

import tools.jackson.databind.json.JsonMapper;

/**
 * Loads messages.jsonl at startup. Rows are inserted in (created_at, id) order, so the initial
 * seq order is chronological with a deterministic tiebreak for rows sharing a created_at.
 *
 * <p>Runs during bean initialization (not as an ApplicationRunner) so loading completes before the
 * web server starts accepting requests.
 */
@Component
public class DataLoader implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(DataLoader.class);

    private final MessageRepository repository;
    private final JsonMapper json;
    private final Path dataFile;

    public DataLoader(MessageRepository repository, JsonMapper json, AppProperties props) {
        this.repository = repository;
        this.json = json;
        this.dataFile = Path.of(props.dataFile());
    }

    @Override
    public void afterPropertiesSet() throws IOException {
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
