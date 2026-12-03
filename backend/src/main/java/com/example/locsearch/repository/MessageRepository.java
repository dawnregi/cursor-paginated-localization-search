package com.example.locsearch.repository;

import java.util.Map;
import java.util.SortedSet;

import com.example.locsearch.model.Message;
import com.example.locsearch.model.MessageFilter;
import com.example.locsearch.model.Page;
import com.example.locsearch.model.UpsertResult;

public interface MessageRepository {

    /** Rows matching {@code filter} with ordering key strictly greater than {@code afterSeq}, ascending, at most {@code limit}. */
    Page findPage(MessageFilter filter, long afterSeq, int limit);

    /** Create (new id) or update (known id). New rows are ordered after every existing row. */
    UpsertResult upsert(Message message);

    /** Distinct tenant / locale / module values, for the UI dropdowns. */
    Map<String, SortedSet<String>> facets();

    int count();
}
