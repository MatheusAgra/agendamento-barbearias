import { useEffect, type MouseEvent } from 'react';
import { BRAND_NAME, BRAND_TAGLINE } from '../../shared/brand';
import { Icon } from '../../shared/components/Icon';
import styles from './LegalPage.module.css';

type LegalPageProps = {
  kind: 'privacy' | 'terms';
  onNavigateHome: () => void;
  onNavigateLogin: () => void;
};

function handleSpaNavigation(
  event: MouseEvent<HTMLAnchorElement>,
  callback: () => void,
) {
  if (
    event.defaultPrevented ||
    event.button !== 0 ||
    event.metaKey ||
    event.ctrlKey ||
    event.shiftKey ||
    event.altKey
  ) {
    return;
  }
  event.preventDefault();
  callback();
}

export function LegalPage({
  kind,
  onNavigateHome,
  onNavigateLogin,
}: LegalPageProps) {
  const isPrivacy = kind === 'privacy';
  const title = isPrivacy ? 'Política de Privacidade' : 'Termos de Uso';

  useEffect(() => {
    const previousTitle = document.title;
    document.title = `${title} · ${BRAND_NAME}`;
    return () => {
      document.title = previousTitle;
    };
  }, [title]);

  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <div className={styles.headerInner}>
          <a
            className={styles.brand}
            href="/"
            onClick={(event) => handleSpaNavigation(event, onNavigateHome)}
          >
            <svg
              aria-hidden="true"
              fill="currentColor"
              height="28"
              viewBox="0 0 38 38"
              width="28"
            >
              <rect
                height="30"
                rx="2.5"
                transform="rotate(40 12 2)"
                width="11"
                x="12"
                y="2"
              />
              <rect
                height="30"
                rx="2.5"
                transform="rotate(40 27 6)"
                width="11"
                x="27"
                y="6"
              />
            </svg>
            <span>
              <strong>{BRAND_NAME}</strong>
              <small>{BRAND_TAGLINE}</small>
            </span>
          </a>

          <div className={styles.headerActions}>
            <a
              className={styles.backLink}
              href="/"
              onClick={(event) => handleSpaNavigation(event, onNavigateHome)}
            >
              Voltar para o início
            </a>
            <a
              className={styles.loginLink}
              href="/login"
              onClick={(event) => handleSpaNavigation(event, onNavigateLogin)}
            >
              Entrar
            </a>
          </div>
        </div>
      </header>

      <main className={styles.main}>
        <article className={styles.document}>
          <header className={styles.docHeader}>
            <span className={styles.eyebrow}>
              {isPrivacy ? 'Privacidade e proteção de dados' : 'Regras da plataforma'}
            </span>
            <h1>{title}</h1>
            <p className={styles.docSummary}>
              {isPrivacy
                ? 'Este documento explica quais dados pessoais são tratados pela plataforma para vitrines de barbearias, agendamentos online, gestão de equipe e cobrança da assinatura.'
                : 'Este documento estabelece as condições gerais de uso da plataforma por donos de barbearias, equipes autorizadas e clientes que realizam agendamentos públicos.'}
            </p>
          </header>

          {isPrivacy ? (
            <div className={styles.sections}>
              <section>
                <h2>1. Dados coletados por perfil</h2>
                <p>
                  Coletamos apenas as informações estritamente necessárias para
                  operar cada fluxo da plataforma:
                </p>
                <ul>
                  <li>
                    <strong>Donos de barbearia:</strong> nome completo, e-mail,
                    CPF ou CNPJ (usado para emissão das cobranças da assinatura),
                    senha armazenada exclusivamente em formato criptografado e
                    dados comerciais da barbearia (endereço, telefone, logotipo e
                    expediente).
                  </li>
                  <li>
                    <strong>Equipe da barbearia e da plataforma:</strong> nome,
                    e-mail, função de acesso, foto opcional de perfil e vínculo
                    com os serviços realizados pelo barbeiro.
                  </li>
                  <li>
                    <strong>Clientes finais no agendamento online:</strong> nome
                    completo, telefone/WhatsApp, e-mail, observação opcional e
                    dados do horário reservado (serviço, profissional, data e
                    código da reserva), sem exigir criação de conta.
                  </li>
                </ul>
              </section>

              <section>
                <h2>2. Finalidade e compartilhamento</h2>
                <p>
                  Os dados de clientes finais são utilizados exclusivamente para
                  confirmar, lembrar, exibir e permitir o cancelamento do
                  agendamento junto à barbearia escolhida. Não comercializamos
                  dados pessoais nem exibimos telefones internos de barbeiros na
                  página pública.
                </p>
                <p>
                  Informações fiscais e cadastrais do dono da barbearia são
                  compartilhadas com o provedor de pagamento Asaas apenas na
                  medida necessária para processar a assinatura mensal e suas
                  cobranças.
                </p>
              </section>

              <section>
                <h2>3. Segurança, acesso e isolamento</h2>
                <p>
                  Todas as senhas são protegidas por algoritmo criptográfico
                  irreversível (hash BCrypt) e links temporários de convite ou
                  recuperação de senha ficam gravados apenas por resumo
                  criptográfico (SHA-256). O servidor valida identidade, perfil e
                  vínculo com a barbearia em cada requisição privada.
                </p>
              </section>

              <section>
                <h2>4. Seus direitos na LGPD</h2>
                <p>
                  Em conformidade com a Lei Geral de Proteção de Dados (Lei nº
                  13.709/2018), titulares podem solicitar confirmação de
                  tratamento, acesso, correção de dados incompletos ou exclusão
                  quando aplicável. Clientes de barbearias podem entrar em
                  contato diretamente com o estabelecimento responsável pelo
                  atendimento ou pelos canais oficiais divulgados na publicação
                  comercial.
                </p>
              </section>
            </div>
          ) : (
            <div className={styles.sections}>
              <section>
                <h2>1. Objeto da plataforma</h2>
                <p>
                  A plataforma disponibiliza página pública para barbearias,
                  sistema de agendamento online sem necessidade de login do
                  cliente e painel operacional para controle de agenda, bloqueios
                  de horário, equipe, lembretes e relatórios.
                </p>
              </section>

              <section>
                <h2>2. Cadastro e assinatura mensal</h2>
                <p>
                  O cadastro da barbearia pelo dono é liberado somente após a
                  confirmação no servidor do pagamento da assinatura mensal via
                  Pix ou cartão de crédito junto ao provedor Asaas. Em caso de
                  atraso, aplica-se o prazo de carência configurado na
                  plataforma antes do bloqueio operacional de edições e novos
                  agendamentos.
                </p>
                <p>
                  No cancelamento da assinatura, o acesso permanece ativo até o
                  encerramento do período já pago. A plataforma também pode
                  suspender barbearias por motivo administrativo registrado em
                  auditoria, interrompendo a exibição pública e edições até
                  eventual reativação.
                </p>
              </section>

              <section>
                <h2>3. Responsabilidades da barbearia</h2>
                <p>
                  Cada barbearia é integralmente responsável pela veracidade das
                  informações publicadas (preços, serviços, horários, endereço e
                  imagens enviadas), pela gestão das contas de seus gerentes e
                  barbeiros e pelo cumprimento dos atendimentos confirmados.
                </p>
              </section>

              <section>
                <h2>4. Agendamento e cancelamento por clientes</h2>
                <p>
                  As reservas respeitam a disponibilidade real calculada pelo
                  expediente e pelas regras de antecedência configuradas pela
                  barbearia, com proteção no banco de dados contra agendamentos
                  sobrepostos para o mesmo profissional.
                </p>
                <p>
                  O cancelamento online fica disponível até o prazo limite em
                  horas definido por cada barbearia usando o link de
                  acompanhamento ou o par código e e-mail da reserva. Após esse
                  prazo, alterações dependem de contato direto com o
                  estabelecimento.
                </p>
              </section>
            </div>
          )}

          <aside className={styles.publicationNote}>
            <Icon name="fileText" size={18} strokeWidth={1.6} />
            <p>
              <strong>Nota editorial:</strong> os dados comerciais definitivos
              (razão social, CNPJ, endereço de sede, foro e canal oficial de
              suporte e encarregado de dados) serão atualizados neste documento na
              publicação comercial da plataforma.
            </p>
          </aside>
        </article>
      </main>
    </div>
  );
}
