## Context

Hoje a barra lateral mostra nome e papel da pessoa como texto sem ação. O botão de conta no topo abre um menu com a mesma identidade e “Sair da conta”. A sessão já fornece nome, e-mail e papel; o fluxo de saída já encerra a sessão no servidor.

## Goals / Non-Goals

**Goals:**
- Concentrar o acesso às ações da conta no resumo de usuário do rodapé da barra lateral.
- Remover o controle de conta da barra superior em computador e celular.
- Permitir consultar nome, e-mail e papel da sessão atual sem editar dados.
- Manter a saída usando o fluxo existente.

**Non-Goals:**
- Alterar dados da conta, senha ou permissões.
- Criar nova rota, endpoint ou recurso no servidor.
- Acrescentar ações além de consultar o perfil e sair.

## Decisions

- O resumo do usuário no rodapé será um botão com nome acessível e indicação de expansão. Ele abrirá um menu ancorado ali com “Ver perfil” e “Sair da conta”. Isso mantém a localização pedida e reaproveita o padrão de menu da interface.
- “Ver perfil” abrirá uma janela de consulta usando os dados da sessão já carregada. Uma janela é suficiente para os três campos disponíveis e evita criar uma rota sem necessidade. O componente de detalhes existente usa o elemento HTML `dialog` e serve de referência para foco e fechamento acessíveis.
- “Sair da conta” continuará chamando o mesmo `onLogout`; a mudança é somente o local de acesso. A barra superior deixará de renderizar o controle e seus estilos.
- No celular, as ações ficam na barra lateral recolhida. A pessoa abre a navegação e acessa o resumo no rodapé, mantendo um único local para a conta em todos os tamanhos.

## Risks / Trade-offs

- [Ações menos visíveis em telas pequenas porque ficam dentro da navegação recolhida] → manter o botão de abertura da navegação acessível e o resumo da conta visível ao abrir a barra lateral.
- [Menu ou janela podem perder o foco ao fechar] → devolver o foco ao controle que abriu a interação e permitir fechamento por Escape.
- [Dados do perfil limitados aos campos disponíveis na sessão] → exibir somente nome, e-mail e papel; não sugerir edição ou dados não fornecidos.
