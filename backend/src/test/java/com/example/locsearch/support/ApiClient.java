package com.example.locsearch.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.example.locsearch.dto.SearchResponse;
import com.example.locsearch.model.Message;

import tools.jackson.databind.json.JsonMapper;

/** Thin HTTP client over MockMvc so tests read like a real API consumer. */
public class ApiClient {

    private final MockMvc mvc;
    private final JsonMapper json;

    public ApiClient(MockMvc mvc, JsonMapper json) {
        this.mvc = mvc;
        this.json = json;
    }

    public MvcResult rawSearch(Map<String, String> params) throws Exception {
        MockHttpServletRequestBuilder req = get("/api/messages");
        params.forEach(req::queryParam);
        return mvc.perform(req).andReturn();
    }

    public SearchResponse search(Map<String, String> filters, int limit, String cursor) throws Exception {
        Map<String, String> params = new java.util.HashMap<>(filters);
        params.put("limit", String.valueOf(limit));
        if (cursor != null) {
            params.put("cursor", cursor);
        }
        MvcResult r = rawSearch(params);
        if (r.getResponse().getStatus() != 200) {
            throw new AssertionError("search failed: " + r.getResponse().getStatus() + " "
                    + r.getResponse().getContentAsString());
        }
        return json.readValue(r.getResponse().getContentAsString(), SearchResponse.class);
    }

    public MvcResult ingest(String body) throws Exception {
        return mvc.perform(post("/api/messages").contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
    }

    public String toJson(Message m) {
        return json.writeValueAsString(m);
    }

    /** Hook invoked after each page is received, before the next one is requested. */
    @FunctionalInterface
    public interface BetweenPages {
        void afterPage(int pageNumber, SearchResponse page) throws Exception;
    }

    /** Pages until next_cursor is null; returns every item in the order received. */
    public List<Message> iterate(Map<String, String> filters, int limit, BetweenPages hook) throws Exception {
        List<Message> seen = new ArrayList<>();
        String cursor = null;
        int pageNumber = 0;
        do {
            SearchResponse page = search(filters, limit, cursor);
            seen.addAll(page.items());
            pageNumber++;
            cursor = page.nextCursor();
            if (cursor != null) {
                hook.afterPage(pageNumber, page);
            }
        } while (cursor != null);
        return seen;
    }
}
