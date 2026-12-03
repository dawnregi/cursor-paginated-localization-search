package com.example.locsearch.dto;

import com.example.locsearch.model.Message;
import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record IngestRequest(
        @NotBlank @Size(max = 128) @Pattern(regexp = TRIMMED, message = NO_SPACES) String id,
        @NotBlank @Size(max = 64) @Pattern(regexp = TRIMMED, message = NO_SPACES) String tenant,
        @NotBlank @Size(max = 64) @Pattern(regexp = TRIMMED, message = NO_SPACES) String locale,
        @NotBlank @Size(max = 128) @Pattern(regexp = TRIMMED, message = NO_SPACES) String module,
        @NotBlank @Size(max = 256) @Pattern(regexp = TRIMMED, message = NO_SPACES) String code,
        @NotBlank @Size(max = 4000) String message,
        @NotBlank @JsonProperty("created_at") String createdAt,
        @NotBlank @JsonProperty("updated_at") String updatedAt) {

    /** Key fields must not start or end with whitespace: " pb " would otherwise become a separate tenant. */
    static final String TRIMMED = "\\S(?:.*\\S)?";
    static final String NO_SPACES = "must not be blank or have leading/trailing whitespace";

    /** Builds the stored message with the given (already normalised) timestamps. */
    public Message toMessage(String normalisedCreatedAt, String normalisedUpdatedAt) {
        return new Message(id, tenant, locale, module, code, message, normalisedCreatedAt, normalisedUpdatedAt);
    }
}
