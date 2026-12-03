package com.example.locsearch.dto;

import com.example.locsearch.model.Message;
import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record IngestRequest(
        @NotBlank @Size(max = 128) String id,
        @NotBlank @Size(max = 64) String tenant,
        @NotBlank @Size(max = 64) String locale,
        @NotBlank @Size(max = 128) String module,
        @NotBlank @Size(max = 256) String code,
        @NotBlank @Size(max = 4000) String message,
        @NotBlank @JsonProperty("created_at") String createdAt,
        @NotBlank @JsonProperty("updated_at") String updatedAt) {

    public Message toMessage() {
        return new Message(id, tenant, locale, module, code, message, createdAt, updatedAt);
    }
}
