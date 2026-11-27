import { useState, type CSSProperties } from 'react';
import { Icon } from '../../shared/components/Icon';
import {
  ACCENT_ON_COLOR,
  resolveAccentColor,
  type AccentColorKey,
} from './accentPalette';
import { cleanInstagramHandle, getInitials } from './catalogHelpers';
import styles from './BarbershopPreviewCard.module.css';

type BarbershopPreviewCardProps = {
  name: string;
  city: string;
  state: string;
  phone: string;
  slug: string;
  description?: string;
  addressLine?: string;
  neighborhood?: string;
  instagramHandle?: string;
  accentColor?: AccentColorKey;
  logoUrl?: string | null;
  savedSlug?: string;
  showPublicActions?: boolean;
  caption?: string;
};

export function BarbershopPreviewCard({
  name,
  city,
  state,
  phone,
  slug,
  description,
  addressLine,
  neighborhood,
  instagramHandle,
  accentColor,
  logoUrl,
  savedSlug,
  showPublicActions = false,
  caption = 'Prévia do endereço público',
}: BarbershopPreviewCardProps) {
  const [copied, setCopied] = useState(false);
  const [copyError, setCopyError] = useState<string | null>(null);
  const [failedLogoUrl, setFailedLogoUrl] = useState<string | null>(null);

  const displayName = name.trim() || 'Nome da sua barbearia';
  const showLogoImage = Boolean(logoUrl) && failedLogoUrl !== logoUrl;
  const displaySlug = slug.trim() || 'sua-barbearia';
  const targetSlug = (savedSlug ?? slug).trim();
  const hasUnsavedSlug = Boolean(
    showPublicActions && savedSlug && slug.trim() && slug.trim() !== savedSlug,
  );

  const cityStateParts = [city.trim(), state.trim()].filter(Boolean);
  const cityStateText =
    cityStateParts.length > 0 ? cityStateParts.join(' - ') : 'Cidade - UF';
  const displayLocation = neighborhood?.trim()
    ? `${neighborhood.trim()} · ${cityStateText}`
    : cityStateText;

  const displayPhone = phone.trim() || '(00) 00000-0000';
  const cleanDescription = description?.trim() ?? '';
  const cleanAddress = addressLine?.trim() ?? '';
  const cleanInstagram = cleanInstagramHandle(instagramHandle);

  const accent = resolveAccentColor(accentColor);
  const previewStyle = {
    '--preview-accent': accent.hex,
    '--preview-accent-hover': accent.hover,
    '--preview-on-accent': ACCENT_ON_COLOR,
  } as CSSProperties;

  async function handleCopyLink() {
    if (!targetSlug) return;
    setCopyError(null);
    const publicUrl = `${window.location.origin}/b/${encodeURIComponent(targetSlug)}`;
    try {
      if (navigator.clipboard?.writeText) {
        await navigator.clipboard.writeText(publicUrl);
        setCopied(true);
        window.setTimeout(() => setCopied(false), 2400);
        return;
      }
    } catch {
      // Continua para tentativa de cópia alternativa quando a área de transferência estiver bloqueada.
    }

    const input = document.createElement('input');
    input.value = publicUrl;
    input.setAttribute('readonly', '');
    input.style.position = 'fixed';
    input.style.opacity = '0';
    document.body.appendChild(input);
    input.select();
    try {
      if (document.execCommand('copy')) {
        setCopied(true);
        window.setTimeout(() => setCopied(false), 2400);
        return;
      }
    } catch {
      // Informa falha amigável abaixo.
    } finally {
      document.body.removeChild(input);
    }

    setCopyError('Não foi possível copiar automaticamente. Copie pela barra de endereço.');
  }

  return (
    <aside
      className={styles.previewWrapper}
      aria-label={caption}
      style={previewStyle}
    >
      <div className={styles.previewHeader}>
        <span className={styles.previewCaption}>{caption}</span>
        <span className={styles.liveTag}>
          <span className={styles.liveDot} aria-hidden="true" />
          <span>Atualização ao vivo</span>
        </span>
      </div>

      <div className={styles.card}>
        <div className={styles.addressBar}>
          <Icon name="link" size={16} strokeWidth={1.5} />
          <span className={styles.addressUrl}>
            <span className={styles.addressPrefix}>/b/</span>
            <strong>{displaySlug}</strong>
          </span>
        </div>

        <div className={styles.identityRow}>
          {showLogoImage ? (
            <img
              alt={`Logotipo de ${displayName}`}
              className={styles.logoImage}
              onError={() => setFailedLogoUrl(logoUrl ?? null)}
              src={logoUrl ?? undefined}
            />
          ) : (
            <span className={styles.monogram} aria-hidden="true">
              {getInitials(displayName)}
            </span>
          )}
          <div className={styles.identity}>
            <h2 className={!name.trim() ? styles.placeholderText : undefined}>
              {displayName}
            </h2>
            <p
              className={
                cityStateParts.length === 0 ? styles.placeholderText : undefined
              }
            >
              {displayLocation}
            </p>
          </div>
        </div>

        {cleanDescription ? (
          <p className={styles.description}>{cleanDescription}</p>
        ) : showPublicActions ? (
          <p className={styles.descriptionPlaceholder}>
            Adicione uma descrição curta para apresentar sua barbearia aos
            clientes.
          </p>
        ) : null}

        <dl className={styles.metaList}>
          <div>
            <dt>WhatsApp e telefone</dt>
            <dd className={!phone.trim() ? styles.placeholderText : undefined}>
              {displayPhone}
            </dd>
          </div>
          {cleanAddress ? (
            <div>
              <dt>Endereço</dt>
              <dd>{cleanAddress}</dd>
            </div>
          ) : null}
          {cleanInstagram ? (
            <div>
              <dt>Instagram</dt>
              <dd>@{cleanInstagram}</dd>
            </div>
          ) : null}
          <div>
            <dt>Cor de destaque</dt>
            <dd className={styles.accentMeta}>
              <span className={styles.accentDot} aria-hidden="true" />
              <span>{accent.label}</span>
            </dd>
          </div>
        </dl>

        {showPublicActions && targetSlug ? (
          <div className={styles.publicActions}>
            <a
              className={styles.publicLinkButton}
              href={`/b/${encodeURIComponent(targetSlug)}`}
              rel="noopener noreferrer"
              target="_blank"
            >
              <Icon name="globe" size={16} strokeWidth={1.6} />
              <span>Abrir página pública</span>
              <Icon name="externalLink" size={15} strokeWidth={1.6} />
            </a>

            <button
              className={styles.copyButton}
              onClick={() => void handleCopyLink()}
              type="button"
            >
              <Icon
                name={copied ? 'check' : 'copy'}
                size={15}
                strokeWidth={1.6}
              />
              <span>{copied ? 'Link copiado' : 'Copiar link'}</span>
            </button>

            {hasUnsavedSlug ? (
              <p className={styles.unsavedSlugNote}>
                Salve as alterações para atualizar o endereço público para /b/
                {slug.trim()}.
              </p>
            ) : null}

            {copyError ? (
              <p className={styles.copyError} role="alert">
                {copyError}
              </p>
            ) : null}
          </div>
        ) : null}
      </div>
    </aside>
  );
}
