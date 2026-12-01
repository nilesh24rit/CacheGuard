package com.cacheguard.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Payload accepted by the login endpoint.
 */
public record LoginRequest(
        @NotBlank @Size(max = 64) @Pattern(regexp = "[A-Za-z0-9._-]+") String username,
        @NotBlank @Size(max = 256) String password,
        @Size(max = 45) @Pattern(regexp = "[0-9A-Fa-f:.]+") String ip,
        @Size(max = 128) @Pattern(regexp = "[A-Za-z0-9._:-]+") String deviceId
) {
}
