package com.barberplatform.barbershops.api;

import com.barberplatform.identity.api.ActionLinkResponse;

public record CreateBarbershopStaffResponse(BarbershopStaffMemberResponse member, ActionLinkResponse actionLink) {
}
