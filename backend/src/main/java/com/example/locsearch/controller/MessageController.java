package com.example.locsearch.controller;

import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.locsearch.dto.IngestRequest;
import com.example.locsearch.dto.SearchResponse;
import com.example.locsearch.exception.BadRequestException;
import com.example.locsearch.model.Message;
import com.example.locsearch.model.MessageFilter;
import com.example.locsearch.model.UpsertResult;
import com.example.locsearch.service.MessageService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class MessageController {

    private static final Set<String> SEARCH_PARAMS = Set.of("tenant", "locale", "module", "limit", "cursor");

    private final MessageService service;

    @GetMapping("/messages")
    public SearchResponse search(HttpServletRequest request,
                                 @RequestParam(required = false) String tenant,
                                 @RequestParam(required = false) String locale,
                                 @RequestParam(required = false) String module,
                                 @RequestParam(required = false) Integer limit,
                                 @RequestParam(required = false) String cursor) {
        rejectUnknownParams(request);
        return service.search(new MessageFilter(tenant, locale, module), limit, cursor);
    }

    @PostMapping("/messages")
    public ResponseEntity<Message> ingest(@Valid @RequestBody IngestRequest body) {
        UpsertResult result = service.ingest(body);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.message());
    }

    @GetMapping("/facets")
    public Map<String, SortedSet<String>> facets() {
        return service.facets();
    }

    private static void rejectUnknownParams(HttpServletRequest request) {
        Map<String, String[]> params = request.getParameterMap();
        TreeSet<String> unknown = new TreeSet<>(params.keySet());
        unknown.removeAll(SEARCH_PARAMS);
        if (!unknown.isEmpty()) {
            throw new BadRequestException("unsupported_parameter",
                    "Unsupported query parameter(s): " + String.join(", ", unknown)
                            + ". Pagination is cursor-based: pass the previous response's next_cursor as 'cursor'.");
        }
        // Spring would join ?tenant=pb&tenant=mz into "pb,mz" and silently match nothing.
        TreeSet<String> repeated = new TreeSet<>();
        params.forEach((name, values) -> {
            if (values.length > 1) {
                repeated.add(name);
            }
        });
        if (!repeated.isEmpty()) {
            throw new BadRequestException("invalid_parameter",
                    "Parameter(s) given more than once: " + String.join(", ", repeated) + ". Each filter takes one value.");
        }
    }
}
