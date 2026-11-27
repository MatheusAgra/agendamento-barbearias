import { useEffect, useState, type MouseEvent } from 'react';
import { errorMessage } from '../../shared/api/http';
import { BRAND_NAME, BRAND_TAGLINE } from '../../shared/brand';
import { Feedback, LoadingBlock } from '../../shared/components/Feedback';
import { Icon } from '../../shared/components/Icon';
import { formatCurrency } from '../platform/overview/components/overviewFormat';
import { getPublicPlatformInfo, type PublicPlatformInfo } from './publicApi';
import styles from './LandingPage.module.css';

type LandingPageProps = {
  onNavigateLogin: () => void;
  onNavigateRegister: () => void;
  onNavigatePrivacy: () => void;
  onNavigateTerms: () => void;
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

export function LandingPage({
  onNavigateLogin,
  onNavigateRegister,
  onNavigatePrivacy,
  onNavigateTerms,
}: LandingPageProps) {
  const [platformInfo, setPlatformInfo] = useState<PublicPlatformInfo | null>(
    null,
  );
  const [loadingPlan, setLoadingPlan] = useState(true);
  const [planError, setPlanError] = useState<string | null>(null);
  const [planRevision, setPlanRevision] = useState(0);

  useEffect(() => {
    const previousTitle = document.title;
    document.title = `${BRAND_NAME} · ${BRAND_TAGLINE}`;
    return () => {
      document.title = previousTitle;
    };
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    setLoadingPlan(true);
    setPlanError(null);

    getPublicPlatformInfo(controller.signal)
      .then((info) => {
        if (!controller.signal.aborted) {
          setPlatformInfo(info);
        }
      })
      .catch((cause: unknown) => {
        if (!controller.signal.aborted) {
          setPlatformInfo(null);
          setPlanError(errorMessage(cause));
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setLoadingPlan(false);
        }
      });

    return () => controller.abort();
  }, [planRevision]);

  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <div className={styles.headerInner}>
          <a className={styles.brand} href="/">
            <svg
              aria-hidden="true"
              fill="currentColor"
              height="30"
              viewBox="0 0 38 38"
              width="30"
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

          <nav aria-label="Navegação principal" className={styles.navLinks}>
            <a href="#como-funciona">Como funciona</a>
            <a href="#recursos">Recursos</a>
            <a href="#assinatura">Assinatura</a>
          </nav>

          <div className={styles.headerActions}>
            <a
              className={styles.loginLink}
              href="/login"
              onClick={(event) => handleSpaNavigation(event, onNavigateLogin)}
            >
              Entrar
            </a>
            <a
              className={styles.registerButton}
              href="/register"
              onClick={(event) =>
                handleSpaNavigation(event, onNavigateRegister)
              }
            >
              Criar conta
            </a>
          </div>
        </div>
      </header>

      <main className={styles.main}>
        <section aria-labelledby="landing-hero-title" className={styles.hero}>
          <div className={styles.heroCopy}>
            <span className={styles.eyebrow}>Gestão para barbearias</span>
            <h1 id="landing-hero-title">
              Vitrine pública, agenda online sem conflitos e equipe organizada
            </h1>
            <p className={styles.lead}>
              Publique o endereço{' '}
              <span className={styles.monoInline}>/b/sua-barbearia</span> para
              seus clientes reservarem horários sem criar conta, com trava no
              banco de dados contra horários duplicados e painel completo para
              donos, gerentes e barbeiros.
            </p>
            <div className={styles.heroActions}>
              <a
                className={styles.primaryCta}
                href="/register"
                onClick={(event) =>
                  handleSpaNavigation(event, onNavigateRegister)
                }
              >
                <span>Criar conta da barbearia</span>
                <Icon name="arrowRight" size={16} strokeWidth={1.7} />
              </a>
              <a
                className={styles.secondaryCta}
                href="/login"
                onClick={(event) => handleSpaNavigation(event, onNavigateLogin)}
              >
                Entrar no painel
              </a>
            </div>
          </div>

          <aside
            aria-label="Resumo operacional da plataforma"
            className={styles.heroPanel}
          >
            <p className={styles.panelEyebrow}>O que já vem pronto</p>
            <dl className={styles.specList}>
              <div>
                <dt>Vitrine pública própria</dt>
                <dd>
                  Endereço curto em{' '}
                  <span className={styles.monoInline}>/b/sua-barbearia</span>{' '}
                  com logotipo, fotos dos barbeiros, serviços e horários.
                </dd>
              </div>
              <div>
                <dt>Agendamento sem login para o cliente</dt>
                <dd>
                  Escolha de serviço, barbeiro ou qualquer profissional livre,
                  data, horário e confirmação imediata com código único.
                </dd>
              </div>
              <div>
                <dt>Proteção contra conflito no banco</dt>
                <dd>
                  Dois clientes não conseguem reservar o mesmo profissional no
                  mesmo horário, mesmo em acessos simultâneos.
                </dd>
              </div>
              <div>
                <dt>Cancelamento com prazo configurável</dt>
                <dd>
                  O cliente consulta ou cancela pelo link da reserva ou por
                  código e e-mail respeitando o prazo definido por você.
                </dd>
              </div>
            </dl>
          </aside>
        </section>

        <section
          aria-labelledby="steps-heading"
          className={styles.section}
          id="como-funciona"
        >
          <div className={styles.sectionIntro}>
            <span className={styles.eyebrow}>Entrada guiada</span>
            <h2 id="steps-heading">Da criação da conta à agenda publicada</h2>
            <p>
              Todo o início segue três etapas claras e com liberação conferida
              no servidor.
            </p>
          </div>

          <ol className={styles.stepsGrid}>
            <li className={styles.stepCard}>
              <span className={styles.stepNumber}>1</span>
              <h3>Crie sua conta</h3>
              <p>
                Cadastre seu nome, e-mail, senha e CPF ou CNPJ para emissão das
                cobranças da barbearia.
              </p>
            </li>
            <li className={styles.stepCard}>
              <span className={styles.stepNumber}>2</span>
              <h3>Ative a assinatura mensal</h3>
              <p>
                Pague por Pix ou cartão de crédito no checkout seguro do Asaas.
                A liberação acontece automaticamente após confirmação.
              </p>
            </li>
            <li className={styles.stepCard}>
              <span className={styles.stepNumber}>3</span>
              <h3>Publique sua vitrine e comece a agendar</h3>
              <p>
                Cadastre serviços, equipe, logotipo e expediente para receber
                reservas online e manuais no painel.
              </p>
            </li>
          </ol>
        </section>

        <section
          aria-labelledby="features-heading"
          className={styles.section}
          id="recursos"
        >
          <div className={styles.sectionIntro}>
            <span className={styles.eyebrow}>Recursos do dia a dia</span>
            <h2 id="features-heading">
              Feito para a rotina da recepção e da cadeira
            </h2>
            <p>
              Cada perfil vê e executa exatamente o que precisa, mantendo
              separação estrita entre estabelecimentos.
            </p>
          </div>

          <div className={styles.featuresGrid}>
            <article className={styles.featureCard}>
              <span className={styles.featureIcon} aria-hidden="true">
                <Icon name="calendar" size={20} strokeWidth={1.6} />
              </span>
              <h3>Agenda inteligente anti-conflito</h3>
              <p>
                Cálculo automático de horários disponíveis por serviço, intervalo
                e expediente, com bloqueio de folgas e encaixes manuais no
                painel.
              </p>
            </article>

            <article className={styles.featureCard}>
              <span className={styles.featureIcon} aria-hidden="true">
                <Icon name="barbershops" size={20} strokeWidth={1.6} />
              </span>
              <h3>Vitrine personalizada com logo e fotos</h3>
              <p>
                Apresente logotipo da barbearia, fotos dos profissionais, paleta
                de destaque no tema escuro, horários em tempo real e link direto
                para WhatsApp.
              </p>
            </article>

            <article className={styles.featureCard}>
              <span className={styles.featureIcon} aria-hidden="true">
                <Icon name="team" size={20} strokeWidth={1.6} />
              </span>
              <h3>Contas para barbeiros e gerentes</h3>
              <p>
                Convide gerentes para administrar catálogo e agenda geral, e dê
                acesso individual aos barbeiros para acompanharem apenas seus
                próprios atendimentos.
              </p>
            </article>

            <article className={styles.featureCard}>
              <span className={styles.featureIcon} aria-hidden="true">
                <Icon name="barChart" size={20} strokeWidth={1.6} />
              </span>
              <h3>Lembretes e relatórios</h3>
              <p>
                Acompanhe faturamento realizado e previsto, serviços mais
                procurados, taxa de comparecimento, registro de notificações e
                exportação em CSV (planilha).
              </p>
            </article>
          </div>
        </section>

        <section
          aria-labelledby="pricing-heading"
          className={styles.section}
          id="assinatura"
        >
          <div className={styles.sectionIntro}>
            <span className={styles.eyebrow}>Assinatura da plataforma</span>
            <h2 id="pricing-heading">Plano único e transparente</h2>
            <p>
              Valores e prazo de carência atualizados diretamente pela
              configuração oficial da plataforma.
            </p>
          </div>

          {loadingPlan ? (
            <LoadingBlock label="Carregando condições da assinatura" />
          ) : planError ? (
            <Feedback
              description={planError}
              onRetry={() => setPlanRevision((value) => value + 1)}
              title="Não foi possível carregar os detalhes do plano"
            />
          ) : platformInfo ? (
            <div className={styles.pricingCard}>
              <div className={styles.pricingMain}>
                <span className={styles.planLabel}>
                  {platformInfo.planAvailable && platformInfo.planName
                    ? platformInfo.planName
                    : 'Assinatura mensal'}
                </span>

                {platformInfo.planAvailable &&
                platformInfo.planAmountMinor !== null ? (
                  <div className={styles.priceRow}>
                    <strong className={styles.priceValue}>
                      {formatCurrency(platformInfo.planAmountMinor)}
                    </strong>
                    <span className={styles.pricePeriod}>/ mês</span>
                  </div>
                ) : (
                  <p className={styles.planConfiguredNote}>
                    Assinatura mensal configurada pela plataforma
                  </p>
                )}

                <p className={styles.graceNote}>
                  {platformInfo.gracePeriodDays > 0
                    ? `Carência de ${platformInfo.gracePeriodDays} ${
                        platformInfo.gracePeriodDays === 1
                          ? 'dia corrido'
                          : 'dias corridos'
                      } após o vencimento antes do bloqueio operacional.`
                    : 'Sem dias adicionais de carência após o vencimento civil.'}
                </p>

                <a
                  className={styles.primaryCta}
                  href="/register"
                  onClick={(event) =>
                    handleSpaNavigation(event, onNavigateRegister)
                  }
                >
                  <span>Começar agora</span>
                  <Icon name="arrowRight" size={16} strokeWidth={1.7} />
                </a>
              </div>

              <ul className={styles.planIncludes}>
                <li>
                  <Icon name="check" size={16} strokeWidth={1.9} />
                  <span>
                    Vitrine pública exclusiva em{' '}
                    <span className={styles.monoInline}>/b/sua-barbearia</span>
                  </span>
                </li>
                <li>
                  <Icon name="check" size={16} strokeWidth={1.9} />
                  <span>
                    Agendamento online sem login e encaixes manuais na recepção
                  </span>
                </li>
                <li>
                  <Icon name="check" size={16} strokeWidth={1.9} />
                  <span>
                    Contas individuais para gerentes e barbeiros da equipe
                  </span>
                </li>
                <li>
                  <Icon name="check" size={16} strokeWidth={1.9} />
                  <span>
                    Relatórios de faturamento, bloqueios de horário e lembretes
                  </span>
                </li>
              </ul>
            </div>
          ) : null}
        </section>
      </main>

      <footer className={styles.footer}>
        <div className={styles.footerInner}>
          <div className={styles.footerBrand}>
            <strong>{BRAND_NAME}</strong>
            <span>{BRAND_TAGLINE}</span>
          </div>
          <div className={styles.footerLinks}>
            <a
              href="/privacy"
              onClick={(event) => handleSpaNavigation(event, onNavigatePrivacy)}
            >
              Política de Privacidade
            </a>
            <a
              href="/terms"
              onClick={(event) => handleSpaNavigation(event, onNavigateTerms)}
            >
              Termos de Uso
            </a>
            <a
              href="/login"
              onClick={(event) => handleSpaNavigation(event, onNavigateLogin)}
            >
              Entrar
            </a>
          </div>
        </div>
      </footer>
    </div>
  );
}
