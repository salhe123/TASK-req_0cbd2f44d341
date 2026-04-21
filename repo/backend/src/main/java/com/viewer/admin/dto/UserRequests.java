package com.viewer.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class UserRequests {

    public record Create(
        @NotBlank @Size(min = 3, max = 100) String username,
        @NotBlank @Size(min = 8, max = 200) String password,
        @NotBlank String role
    ) {}

    public record Update(
        @Size(min = 3, max = 100) String username,
        String role,
        Boolean active
    ) {}

    public record PasswordReset(
        @NotBlank @Size(min = 8, max = 200) String newPassword
    ) {}

    private UserRequests() {}
}
