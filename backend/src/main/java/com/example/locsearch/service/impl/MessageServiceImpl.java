package com.example.locsearch.service.impl;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.SortedSet;

import org.springframework.stereotype.Service;

import com.example.locsearch.dto.IngestRequest;
import com.example.locsearch.dto.SearchResponse;
import com.example.locsearch.exception.BadRequestException;
import com.example.locsearch.model.MessageFilter;
import com.example.locsearch.model.Page;
import com.example.locsearch.model.UpsertResult;
import com.example.locsearch.pagination.CursorCodec;
import com.example.locsearch.repository.MessageRepository;
import com.example.locsearch.service.MessageService;

import lombok.RequiredArgsConstructor;

/** Search and ingest rules. The controller only handles HTTP; everything else lives here. */
@Service
@RequiredArgsConstructor
public class MessageServiceImpl implements MessageService {

    /** The dataset's format: ISO-8601 UTC with exactly three fractional digits, e.g. 2026-07-28T05:34:48.000Z. */
    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);

    private final MessageRepository repository;
    private final CursorCodec cursors;

    @Override
    public SearchResponse search(MessageFilter filter, Integer limit, String cursor) {
        int pageSize = limit == null ? DEFAULT_LIMIT : limit;
        if (pageSize < 1 || pageSize > MAX_LIMIT) {
            throw new BadRequestException("invalid_limit", "limit must be between 1 and " + MAX_LIMIT);
        }
        long generation = repository.generation();
        long afterSeq = (cursor == null || cursor.isEmpty()) ? 0L : cursors.decode(cursor, filter, generation);

        Page page = repository.findPage(filter, afterSeq, pageSize);
        String next = page.lastSeq() == null ? null : cursors.encode(generation, page.lastSeq(), filter);
        return new SearchResponse(page.items(), next, pageSize);
    }

    @Override
    public UpsertResult ingest(IngestRequest request) {
        Instant created = parseInstant("created_at", request.createdAt());
        Instant updated = parseInstant("updated_at", request.updatedAt());
        if (updated.isBefore(created)) {
            throw new BadRequestException("validation_failed", "updated_at must not be before created_at");
        }
        // Store one canonical form (UTC, millisecond precision), whatever offset or precision the client sent.
        return repository.upsert(request.toMessage(TIMESTAMP.format(created), TIMESTAMP.format(updated)));
    }

    @Override
    public Map<String, SortedSet<String>> facets() {
        return repository.facets();
    }

    private static Instant parseInstant(String field, String value) {
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException e) {
            throw new BadRequestException("validation_failed",
                    field + " must be an ISO-8601 timestamp, e.g. 2026-07-28T05:34:48.000Z");
        }
    }
}
