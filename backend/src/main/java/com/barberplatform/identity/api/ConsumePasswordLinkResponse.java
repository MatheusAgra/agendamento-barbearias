package com.barberplatform.identity.api;

public record ConsumePasswordLinkResponse(
        AccountActionPurpose purpose,
        String email
) {
}
