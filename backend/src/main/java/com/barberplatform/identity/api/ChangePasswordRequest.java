package com.barberplatform.identity.api;

public record ChangePasswordRequest(
        String currentPassword,
        String newPassword
) {
}
