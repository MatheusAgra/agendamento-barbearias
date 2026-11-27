package com.barberplatform.identity;

import com.barberplatform.identity.api.ActionLinkResponse;
import com.barberplatform.identity.api.CreateManagerRequest;
import com.barberplatform.identity.api.CreateManagerResponse;
import com.barberplatform.identity.api.PlatformMemberResponse;
import com.barberplatform.identity.api.TeamListResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/platform/team")
public class PlatformTeamController {

    private final PlatformTeamService platformTeamService;

    public PlatformTeamController(PlatformTeamService platformTeamService) {
        this.platformTeamService = platformTeamService;
    }

    @GetMapping
    public TeamListResponse list() {
        return platformTeamService.listTeam();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreateManagerResponse createManager(
            @AuthenticationPrincipal AccountPrincipal actor,
            @RequestBody CreateManagerRequest request
    ) {
        return platformTeamService.createManager(actor, request);
    }

    @PostMapping("/{id}/disable")
    public PlatformMemberResponse disable(
            @AuthenticationPrincipal AccountPrincipal actor,
            @PathVariable("id") UUID id
    ) {
        return platformTeamService.disableMember(actor, id);
    }

    @PostMapping("/{id}/enable")
    public PlatformMemberResponse enable(
            @AuthenticationPrincipal AccountPrincipal actor,
            @PathVariable("id") UUID id
    ) {
        return platformTeamService.enableMember(actor, id);
    }

    @PostMapping("/{id}/reset-link")
    public ActionLinkResponse resetLink(
            @AuthenticationPrincipal AccountPrincipal actor,
            @PathVariable("id") UUID id
    ) {
        return platformTeamService.issueResetLink(actor, id);
    }
}
