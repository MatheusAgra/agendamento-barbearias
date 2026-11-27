## Why

As ações da conta ficam hoje em um botão no canto superior direito, enquanto a identidade da pessoa já aparece no rodapé da barra lateral. Concentrar o acesso ao perfil e à saída nesse rodapé deixa a navegação mais coerente e remove o botão redundante do topo.

## What Changes

- Remover o botão e o menu da conta da barra superior.
- Tornar o resumo da pessoa no rodapé da barra lateral o ponto de acesso às ações da conta.
- Oferecer “Ver perfil” com os dados já presentes na sessão: nome, e-mail e papel, somente para consulta.
- Manter “Sair da conta” ligado ao encerramento de sessão já existente.
- Não incluir edição de dados pessoais nem outras ações que ainda não existem no produto.

## Capabilities

### New Capabilities
- `platform-account-actions`: acesso ao perfil e ao encerramento da sessão pelo resumo da conta na barra lateral.

### Modified Capabilities
- Nenhuma.

## Impact

- Interface em `frontend/src/features/platform/PlatformShell.tsx` e `PlatformShell.module.css`.
- Integração da sessão em `frontend/src/app/App.tsx` para fornecer os dados já disponíveis ao resumo da conta e à visualização do perfil.
- Sem alteração de API, servidor, dependências ou regras de acesso.
