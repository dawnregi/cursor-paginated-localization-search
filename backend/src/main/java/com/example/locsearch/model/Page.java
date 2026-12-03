package com.example.locsearch.model;

import java.util.List;

/** One page from the repository. {@code lastSeq} is the key of the last item, or null if there is no next page. */
public record Page(List<Message> items, Long lastSeq) {
}
