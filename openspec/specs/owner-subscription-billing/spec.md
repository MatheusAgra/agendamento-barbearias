# owner-subscription-billing Specification

## Purpose
Controla o ciclo de conta do dono de barbearia e da assinatura mensal única integrada ao Asaas, incluindo confirmação de pagamento no servidor, carência por atraso, bloqueio automático, cancelamento ao fim do período pago e reativação.

## Requirements

### Requirement: Owner account registration creates an unsubscribed barbershop owner
The system MUST allow a prospective barbershop owner to register an individual account with name, normalized email, password (12 to 72 UTF-8 bytes), and valid Brazilian CPF or CNPJ. Registration MUST always assign the `BARBERSHOP_OWNER` role, reject duplicate emails, and never grant platform administration privileges.

#### Scenario: Register a new barbershop owner account
- **WHEN** an anonymous visitor submits valid name, unique email, password, and CPF or CNPJ
- **THEN** the system creates the account with role `BARBERSHOP_OWNER` and password hash, without creating a barbershop or active subscription

#### Scenario: Reject duplicate email on registration
- **WHEN** a visitor submits an email that already exists regardless of letter case or surrounding spaces
- **THEN** the system rejects registration with a conflict response and preserves the existing account

### Requirement: Barbershop owners can sign in without accessing platform routes
The system MUST allow accounts with role `BARBERSHOP_OWNER` to authenticate via session login and inspect their own session state. Authenticated `BARBERSHOP_OWNER` accounts MUST remain denied on all `/api/platform/**` endpoints.

#### Scenario: Owner signs in and accesses own session
- **WHEN** a `BARBERSHOP_OWNER` submits valid email and password to session login
- **THEN** the system starts an authenticated session with rotated session identifier and returns the owner's role and identity on session lookup

#### Scenario: Owner attempts to access platform administration
- **WHEN** an authenticated `BARBERSHOP_OWNER` requests any endpoint under `/api/platform/**`
- **THEN** the system denies access with HTTP 403

### Requirement: Owner initiates single monthly subscription through Asaas hosted checkout
The system MUST create or reuse an Asaas customer for the authenticated `BARBERSHOP_OWNER` and create a monthly subscription using the server-configured plan name and positive amount in BRL, allowing Pix and credit card on the Asaas hosted payment page. The system MUST NOT accept plan price or payment confirmation status from the browser.

#### Scenario: Start monthly subscription checkout
- **WHEN** an authenticated `BARBERSHOP_OWNER` without an active subscription requests to start a subscription
- **THEN** the system creates a pending subscription linked to that owner, requests the Asaas subscription and hosted payment URL, and returns the payment URL to the browser

#### Scenario: Reject duplicate active subscription checkout
- **WHEN** an authenticated `BARBERSHOP_OWNER` who already has an active subscription requests a new checkout
- **THEN** the system rejects the request and preserves the active subscription

### Requirement: Server verifies Asaas webhooks with authentication and idempotency
The system MUST expose a dedicated Asaas webhook endpoint that validates the configured `asaas-access-token` header using constant-time comparison and records each provider event identifier before applying state changes. Repeated delivery of an already processed event MUST succeed without duplicating invoices or corrupting subscription state.

#### Scenario: Reject unauthenticated webhook call
- **WHEN** a request reaches the Asaas webhook endpoint with a missing or invalid `asaas-access-token` header
- **THEN** the system rejects the request with HTTP 401 and makes no database changes

#### Scenario: Confirm payment on valid Asaas webhook
- **WHEN** an authenticated Asaas webhook reports payment confirmation (`PAYMENT_CONFIRMED` or `PAYMENT_RECEIVED`) for a known subscription
- **THEN** the system marks the corresponding invoice as paid, activates the owner's subscription, updates the next due date, and unlocks barbershop onboarding

#### Scenario: Ignore duplicate webhook event delivery
- **WHEN** the same authenticated Asaas event identifier is delivered more than once
- **THEN** the system acknowledges the request without creating duplicate invoices or changing already-applied state

### Requirement: Overdue subscriptions enter a 5-day grace period before automatic access block
The system MUST evaluate overdue invoices using calendar dates in `America/Sao_Paulo`. An open invoice with positive balance becomes overdue on the day after `due_date`; during the first 5 calendar days of delinquency the owner MUST receive an overdue warning while retaining access, and after 5 calendar days without payment the system MUST automatically block barbershop panel write operations and new bookings until paid.

#### Scenario: Overdue invoice within 5-day grace period
- **WHEN** an owner's invoice is 1 to 5 calendar days past `due_date` in `America/Sao_Paulo`
- **THEN** the billing status reports `grace_period` with the remaining days and keeps the barbershop operational

#### Scenario: Overdue invoice past 5-day grace period
- **WHEN** an owner's invoice is more than 5 calendar days past `due_date` in `America/Sao_Paulo`
- **THEN** the billing status reports `blocked` and the server denies barbershop panel write actions and future public booking creation

#### Scenario: Payment settles an overdue blocked subscription
- **WHEN** an authenticated Asaas webhook confirms payment of the overdue invoice
- **THEN** the system clears the open balance, restores active access, and removes the overdue block

### Requirement: Subscription cancellation preserves access until paid period end and supports reactivation
The system MUST allow an authenticated `BARBERSHOP_OWNER` to cancel their active subscription in Asaas while preserving access until the end of the already-paid billing cycle (`current_period_end`). After access ends or while cancelled, the owner MUST be able to reactivate by generating a new Asaas payment charge, and access MUST only be restored after server-verified payment confirmation.

#### Scenario: Cancel an active subscription
- **WHEN** an authenticated `BARBERSHOP_OWNER` requests subscription cancellation
- **THEN** the system cancels future renewal in Asaas, marks the subscription as cancelled at period end, and preserves barbershop access through `current_period_end`

#### Scenario: Reactivate a cancelled subscription
- **WHEN** an authenticated `BARBERSHOP_OWNER` with a cancelled subscription requests reactivation
- **THEN** the system creates a new Asaas subscription charge and returns its hosted payment URL, keeping access restricted after `current_period_end` until payment confirmation arrives via webhook
