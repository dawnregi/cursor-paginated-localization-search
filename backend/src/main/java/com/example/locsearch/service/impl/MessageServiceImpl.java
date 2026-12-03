package com.example.locsearch.service.impl;

import java.time.Instant;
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

/** Search and ingest rules. The controller only handles HTTP; everything else lives here. */
@Service
public class MessageServiceImpl implements MessageService {

    private final MessageRepository repository;
    private final CursorCodec cursors;

    public MessageServiceImpl(MessageRepository repository, CursorCodec cursors) {
        this.repository = repository;
        this.cursors = cursors;
    }

    @Override
    public SearchResponse search(MessageFilter filter, Integer limit, String cursor) {
        int pageSize = limit == null ? DEFAULT_LIMIT : limit;
        if (pageSize < 1 || pageSize > MAX_LIMIT) {
            throw new BadRequestException("invalid_limit", "limit must be between 1 and " + MAX_LIMIT);
        }
        long afterSeq = (cursor == null || cursor.isEmpty()) ? 0L : cursors.decode(cursor, filter);

        Page page = repository.findPage(filter, afterSeq, pageSize);
        String next = page.lastSeq() == null ? null : cursors.encode(page.lastSeq(), filter);
        return new SearchResponse(page.items(), next, pageSize);
    }

    @Override
    public UpsertResult ingest(IngestRequest request) {
        Instant created = parseInstant("created_at", request.createdAt());
        Instant updated = parseInstant("updated_at", request.updatedAt());
        if (updated.isBefore(created)) {
            throw new BadRequestException("validation_failed", "updated_at must not be before created_at");
        }
        return repository.upsert(request.toMessage());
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
                    field + " must be an ISO-8601 UTC timestamp, e.g. 2026-07-28T05:34:48.000Z");
        }
    }
}
