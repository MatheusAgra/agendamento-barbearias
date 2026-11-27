package com.barberplatform.identity.api;

public record CreateManagerResponse(
        PlatformMemberResponse member,
        ActionLinkResponse actionLink
) {
}
