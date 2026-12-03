package com.example.locsearch.repository.impl;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import org.springframework.stereotype.Repository;

import com.example.locsearch.exception.BadRequestException;
import com.example.locsearch.exception.ImmutableFieldException;
import com.example.locsearch.exception.StaleUpdateException;
import com.example.locsearch.model.Message;
import com.example.locsearch.model.MessageFilter;
import com.example.locsearch.model.Page;
import com.example.locsearch.model.UpsertResult;
import com.example.locsearch.repository.MessageRepository;

/**
 * In-memory repository ordered by a server-assigned sequence number ({@code seq}).
 *
 * <p>New rows get {@code max + 1} under the write lock, so seq order equals visibility order.
 * Updates keep the row's seq, so rows never move. See spec.md section 3.
 */
@Repository
public class InMemoryMessageRepository implements MessageRepository {

    private final TreeMap<Long, Message> bySeq = new TreeMap<>();
    private final Map<String, Long> seqById = new HashMap<>();
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    /** Random per instance: a restart produces a new generation, invalidating earlier cursors. */
    private final long generation = new SecureRandom().nextLong();
    private long lastSeq = 0;

    @Override
    public Page findPage(MessageFilter filter, long afterSeq, int limit) {
        lock.readLock().lock();
        try {
            List<Message> items = new ArrayList<>(limit);
            long lastReturned = afterSeq;
            for (Map.Entry<Long, Message> e : bySeq.tailMap(afterSeq, false).entrySet()) {
                if (!filter.matches(e.getValue())) {
                    continue;
                }
                if (items.size() == limit) {
                    // At least one more matching row exists: there is a next page.
                    return new Page(items, lastReturned);
                }
                items.add(e.getValue());
                lastReturned = e.getKey();
            }
            return new Page(items, null);
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public UpsertResult upsert(Message incoming) {
        lock.writeLock().lock();
        try {
            Long existingSeq = seqById.get(incoming.id());
            if (existingSeq == null) {
                long seq = ++lastSeq;
                bySeq.put(seq, incoming);
                seqById.put(incoming.id(), seq);
                return new UpsertResult(incoming, true);
            }
            Message current = bySeq.get(existingSeq);
            requireUnchanged("tenant", current.tenant(), incoming.tenant());
            requireUnchanged("locale", current.locale(), incoming.locale());
            requireUnchanged("module", current.module(), incoming.module());
            requireUnchanged("code", current.code(), incoming.code());
            Instant incomingUpdated = Instant.parse(incoming.updatedAt());
            if (incomingUpdated.isBefore(Instant.parse(current.createdAt()))) {
                throw new BadRequestException("validation_failed", "updated_at must not be before the stored created_at");
            }
            if (incomingUpdated.isBefore(Instant.parse(current.updatedAt()))) {
                // Out-of-order delivery: never let an older version overwrite a newer one.
                throw new StaleUpdateException("updated_at " + incoming.updatedAt()
                        + " is older than the stored version (" + current.updatedAt() + ")");
            }
            // created_at is owned by the stored row; only message text and updated_at change. seq is kept.
            Message updated = new Message(current.id(), current.tenant(), current.locale(), current.module(),
                    current.code(), incoming.message(), current.createdAt(), incoming.updatedAt());
            bySeq.put(existingSeq, updated);
            return new UpsertResult(updated, false);
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public Map<String, SortedSet<String>> facets() {
        lock.readLock().lock();
        try {
            Map<String, SortedSet<String>> out = new LinkedHashMap<>();
            out.put("tenants", new TreeSet<>());
            out.put("locales", new TreeSet<>());
            out.put("modules", new TreeSet<>());
            for (Message m : bySeq.values()) {
                out.get("tenants").add(m.tenant());
                out.get("locales").add(m.locale());
                out.get("modules").add(m.module());
            }
            return out;
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public long generation() {
        return generation;
    }

    @Override
    public int count() {
        lock.readLock().lock();
        try {
            return bySeq.size();
        } finally {
            lock.readLock().unlock();
        }
    }

    private static void requireUnchanged(String field, String stored, String incoming) {
        if (!Objects.equals(stored, incoming)) {
            throw new ImmutableFieldException(field + " cannot be changed by an update (stored '" + stored
                    + "', got '" + incoming + "')");
        }
    }
}
