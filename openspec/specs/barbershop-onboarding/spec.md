# barbershop-onboarding Specification

## Purpose
Controla a liberação do cadastro da barbearia condicionada ao pagamento confirmado no servidor, o vínculo exclusivo de uma barbearia por conta de dono, a unicidade do endereço público curto (`slug`) e o isolamento rigoroso dos dados privados de cada estabelecimento.

## Requirements

### Requirement: Barbershop creation requires server-verified paid subscription
The system MUST allow an authenticated `BARBERSHOP_OWNER` to create a barbershop only when the server confirms that the owner has an active subscription backed by a verified paid invoice. Browser redirects, success pages, or client-supplied flags MUST NOT unlock barbershop creation.

#### Scenario: Block barbershop creation before payment confirmation
- **WHEN** an authenticated `BARBERSHOP_OWNER` with no subscription or only a pending subscription submits a barbershop creation request
- **THEN** the system rejects the request with HTTP 403 and does not create a barbershop record

#### Scenario: Create barbershop after verified payment confirmation
- **WHEN** an authenticated `BARBERSHOP_OWNER` with a server-confirmed active subscription submits valid name, city, state (`UF`), phone/WhatsApp, and unique `slug`
- **THEN** the system creates the barbershop linked to that owner and atomically links the owner's subscription and invoices to the new barbershop

### Requirement: Each barbershop owner account is limited to one barbershop
The system MUST enforce a 1:1 relationship between a `BARBERSHOP_OWNER` account and a barbershop at both the application and database levels in the first version.

#### Scenario: Reject second barbershop for the same owner
- **WHEN** an authenticated `BARBERSHOP_OWNER` who already owns a barbershop submits a request to create another barbershop
- **THEN** the system rejects the request with HTTP 409 and preserves the existing barbershop

### Requirement: Public short address slug must be normalized and globally unique
The system MUST normalize and validate each barbershop `slug` as lowercase URL-safe kebab-case (`[a-z0-9]+(?:-[a-z0-9]+)*`, excluding reserved application paths) and enforce global uniqueness in the database.

#### Scenario: Reject duplicate barbershop slug
- **WHEN** an owner submits a `slug` already used by another barbershop
- **THEN** the system rejects the request with HTTP 409 and does not create or update the barbershop

#### Scenario: Reject reserved or malformed slug
- **WHEN** an owner submits a `slug` containing spaces, uppercase/special characters, or a reserved path such as `platform`, `login`, or `api`
- **THEN** the system rejects the request with HTTP 400 and explains the allowed format

### Requirement: Private barbershop endpoints strictly isolate establishments by server identity
The system MUST resolve the authorized barbershop exclusively from the authenticated `BARBERSHOP_OWNER` principal on the server. Private barbershop reads and updates MUST ignore or reject attempts to access another barbershop's identifier, even when that identifier is known.

#### Scenario: Owner reads and updates own barbershop profile
- **WHEN** an authenticated `BARBERSHOP_OWNER` with an active subscription requests or updates their own barbershop details
- **THEN** the system returns or updates only the barbershop owned by that authenticated account

#### Scenario: Owner attempts to access another barbershop by identifier
- **WHEN** an authenticated `BARBERSHOP_OWNER` attempts to read or modify a resource belonging to a different barbershop
- **THEN** the system denies access or returns not found without leaking data from the other barbershop

#### Scenario: Platform administrator cannot use owner-only barbershop endpoints
- **WHEN** an authenticated `PLATFORM_OWNER` or `PLATFORM_MANAGER` calls owner-only `/api/barbershop/**` or `/api/billing/**` endpoints
- **THEN** the system denies access with HTTP 403
