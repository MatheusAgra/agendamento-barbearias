# platform-account-actions Specification

## Purpose
TBD - created by archiving change move-platform-account-actions-to-sidebar. Update Purpose after archive.

## Requirements

### Requirement: Platform users access account options from the sidebar profile summary
The platform interface MUST provide the account actions from the signed-in user's summary at the bottom of the sidebar and MUST NOT provide a separate account menu in the top bar.

#### Scenario: Open account options from the sidebar
- **WHEN** a platform user activates the profile summary in the sidebar
- **THEN** the interface shows “Ver perfil” and “Sair da conta” in a menu associated with that summary

#### Scenario: Use the account options with a keyboard
- **WHEN** a user opens or closes the account menu with a keyboard
- **THEN** focus remains visible, Escape closes the menu, and focus returns to the profile summary

### Requirement: Platform users can view their current profile
The platform interface MUST show the signed-in user's name, e-mail address, and platform role in a read-only view opened from “Ver perfil”.

#### Scenario: View current session details
- **WHEN** a platform user selects “Ver perfil”
- **THEN** the interface shows the name, e-mail address, and role from that user's current session without offering edits

### Requirement: Platform users can end their session from the sidebar
The “Sair da conta” action MUST use the existing server-backed session logout flow and its existing success and error behavior.

#### Scenario: Successfully end the session
- **WHEN** the user selects “Sair da conta” and the server accepts the logout request
- **THEN** the interface ends the session and returns to the login page

#### Scenario: Logout request fails
- **WHEN** the user selects “Sair da conta” and the server cannot end the session
- **THEN** the interface keeps the session and shows the existing logout error
