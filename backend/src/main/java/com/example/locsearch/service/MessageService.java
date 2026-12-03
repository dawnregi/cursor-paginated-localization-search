package com.example.locsearch.service;

import java.util.Map;
import java.util.SortedSet;

import com.example.locsearch.dto.IngestRequest;
import com.example.locsearch.dto.SearchResponse;
import com.example.locsearch.model.MessageFilter;
import com.example.locsearch.model.UpsertResult;

/** Search and ingest operations on localization messages. */
public interface MessageService {

    int DEFAULT_LIMIT = 50;
    int MAX_LIMIT = 200;

    /**
     * One page of messages matching {@code filter}, after the position held in {@code cursor}.
     *
     * @param limit  page size, 1..{@value #MAX_LIMIT}; null means {@value #DEFAULT_LIMIT}
     * @param cursor the previous page's {@code next_cursor}; null or empty for the first page
     */
    SearchResponse search(MessageFilter filter, Integer limit, String cursor);

    /** Create a message (new id) or update one (known id). */
    UpsertResult ingest(IngestRequest request);

    /** Distinct tenant / locale / module values. */
    Map<String, SortedSet<String>> facets();
}
