import { useId, useState, type FormEvent } from 'react';
import { Icon } from '../../shared/components/Icon';
import {
  BRAZILIAN_STATES,
  digitsOnly,
  formatBrazilPhone,
  normalizeSlugInput,
  suggestSlug,
  validateSlug,
} from '../auth/document';
import type { Session } from '../auth/session';
import { BarbershopPreviewCard } from './BarbershopPreviewCard';
import { createBarbershop, type BarbershopProfile } from './barbershopApi';
import styles from './BarbershopOnboardingPage.module.css';

type BarbershopOnboardingPageProps = {
  session: Session;
  onCreated: (profile: BarbershopProfile) => void;
};

export function BarbershopOnboardingPage({
  session,
  onCreated,
}: BarbershopOnboardingPageProps) {
  const [name, setName] = useState('');
  const [city, setCity] = useState('');
  const [stateCode, setStateCode] = useState('SP');
  const [phone, setPhone] = useState('');
  const [slug, setSlug] = useState('');
  const [slugEdited, setSlugEdited] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const errorId = useId();
  const slugHintId = useId();

  function handleNameChange(value: string) {
    setName(value);
    if (!slugEdited) {
      setSlug(suggestSlug(value));
    }
  }

  function handleSlugChange(value: string) {
    setSlugEdited(true);
    setSlug(normalizeSlugInput(value));
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting) return;

    const cleanName = name.trim();
    const cleanCity = city.trim();
    const cleanSlug = slug.trim().replace(/-+$/g, '');
    const phoneDigits = digitsOnly(phone);

    if (cleanName.length < 2) {
      setError('Informe o nome da barbearia.');
      return;
    }
    if (cleanCity.length < 2) {
      setError('Informe a cidade da barbearia.');
      return;
    }
    if (!BRAZILIAN_STATES.some((item) => item.code === stateCode)) {
      setError('Selecione o estado (UF) da barbearia.');
      return;
    }
    if (phoneDigits.length < 10 || phoneDigits.length > 11) {
      setError('Informe um telefone ou WhatsApp com DDD válido.');
      return;
    }

    const slugError = validateSlug(cleanSlug);
    if (slugError) {
      setError(slugError);
      return;
    }

    setSubmitting(true);
    setError(null);

    try {
      const created = await createBarbershop(session, {
        name: cleanName,
        city: cleanCity,
        state: stateCode,
        phone: formatBrazilPhone(phoneDigits),
        slug: cleanSlug,
      });
      onCreated(created);
    } catch (cause) {
      setError(
        cause instanceof Error
          ? cause.message
          : 'Não foi possível concluir o cadastro da barbearia.',
      );
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className={styles.layout}>
      <section className={styles.formSection} aria-labelledby="onboarding-title">
        <div className={styles.heading}>
          <h1 id="onboarding-title">Cadastro da barbearia</h1>
          <p>
            Preencha os dados principais do estabelecimento e escolha o
            endereço curto que identificará sua barbearia
          </p>
        </div>

        <form
          className={styles.card}
          noValidate
          onSubmit={handleSubmit}
          aria-describedby={error ? errorId : undefined}
        >
          <div className={styles.field}>
            <label htmlFor="shop-name">Nome da barbearia</label>
            <input
              id="shop-name"
              name="name"
              type="text"
              required
              value={name}
              onChange={(event) => handleNameChange(event.target.value)}
              placeholder="Barbearia Central"
              disabled={submitting}
            />
          </div>

          <div className={styles.rowTwo}>
            <div className={styles.field}>
              <label htmlFor="shop-city">Cidade</label>
              <input
                id="shop-city"
                name="city"
                type="text"
                required
                value={city}
                onChange={(event) => setCity(event.target.value)}
                placeholder="São Paulo"
                disabled={submitting}
              />
            </div>

            <div className={styles.field}>
              <label htmlFor="shop-state">UF</label>
              <select
                id="shop-state"
                name="state"
                value={stateCode}
                onChange={(event) => setStateCode(event.target.value)}
                disabled={submitting}
              >
                {BRAZILIAN_STATES.map((item) => (
                  <option key={item.code} value={item.code}>
                    {item.code} — {item.name}
                  </option>
                ))}
              </select>
            </div>
          </div>

          <div className={styles.field}>
            <label htmlFor="shop-phone">Telefone ou WhatsApp</label>
            <input
              id="shop-phone"
              name="phone"
              type="tel"
              inputMode="tel"
              required
              value={phone}
              onChange={(event) =>
                setPhone(formatBrazilPhone(event.target.value))
              }
              placeholder="(11) 99999-9999"
              disabled={submitting}
            />
          </div>

          <div className={styles.field}>
            <label htmlFor="shop-slug">Endereço curto</label>
            <div className={styles.slugInputWrap}>
              <span className={styles.slugPrefix} aria-hidden="true">
                /b/
              </span>
              <input
                id="shop-slug"
                name="slug"
                type="text"
                autoCapitalize="none"
                spellCheck={false}
                required
                aria-describedby={slugHintId}
                value={slug}
                onChange={(event) => handleSlugChange(event.target.value)}
                placeholder="barbearia-central"
                disabled={submitting}
              />
            </div>
            <p className={styles.fieldHint} id={slugHintId}>
              Letras minúsculas, números e hífens. Exemplo: barbearia-central
            </p>
          </div>

          {error ? (
            <p className={styles.error} id={errorId} role="alert">
              {error}
            </p>
          ) : null}

          <button
            className={styles.submit}
            disabled={submitting}
            type="submit"
          >
            <span>
              {submitting
                ? 'Registrando barbearia…'
                : 'Concluir cadastro da barbearia'}
            </span>
            <Icon name="arrowRight" size={16} strokeWidth={1.5} />
          </button>
        </form>
      </section>

      <div className={styles.previewColumn}>
        <BarbershopPreviewCard
          name={name}
          city={city}
          state={stateCode}
          phone={phone}
          slug={slug}
        />
      </div>
    </div>
  );
}
