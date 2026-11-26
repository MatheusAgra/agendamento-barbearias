import { mutateJson, requestJson } from '../../../shared/api/http';
import type { PasswordLinkPurpose, Session } from '../../auth/session';

export type TeamMemberRole = 'PLATFORM_OWNER' | 'PLATFORM_MANAGER';

export type TeamMemberStatus = 'ACTIVE' | 'PENDING_INVITE' | 'DISABLED';

export type TeamMember = {
  id: string;
  name: string;
  email: string;
  role: TeamMemberRole;
  enabled: boolean;
  status: TeamMemberStatus;
  createdAt: string;
};

export type ActionLink = {
  path: string;
  purpose: PasswordLinkPurpose;
  expiresAt: string;
};

export type CreateTeamManagerPayload = {
  name: string;
  email: string;
};

export type CreateTeamManagerResult = {
  member: TeamMember;
  actionLink: ActionLink;
};

export function listPlatformTeam(signal?: AbortSignal) {
  return requestJson<{ items: TeamMember[] }>('/api/platform/team', {
    signal,
    cache: 'no-store',
  });
}

export function createPlatformManager(
  session: Session,
  payload: CreateTeamManagerPayload,
) {
  return mutateJson<CreateTeamManagerResult>('/api/platform/team', {
    method: 'POST',
    body: payload,
    csrfHeaderName: session.csrfHeaderName,
    csrfToken: session.csrfToken,
  });
}

export function disablePlatformMember(session: Session, memberId: string) {
  return mutateJson<TeamMember>(
    `/api/platform/team/${encodeURIComponent(memberId)}/disable`,
    {
      method: 'POST',
      csrfHeaderName: session.csrfHeaderName,
      csrfToken: session.csrfToken,
    },
  );
}

export function enablePlatformMember(session: Session, memberId: string) {
  return mutateJson<TeamMember>(
    `/api/platform/team/${encodeURIComponent(memberId)}/enable`,
    {
      method: 'POST',
      csrfHeaderName: session.csrfHeaderName,
      csrfToken: session.csrfToken,
    },
  );
}

export function createResetLink(session: Session, memberId: string) {
  return mutateJson<ActionLink>(
    `/api/platform/team/${encodeURIComponent(memberId)}/reset-link`,
    {
      method: 'POST',
      csrfHeaderName: session.csrfHeaderName,
      csrfToken: session.csrfToken,
    },
  );
}
