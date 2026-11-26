import { Icon } from '../../shared/components/Icon';
import styles from './BarbershopPreviewCard.module.css';

type BarbershopPreviewCardProps = {
  name: string;
  city: string;
  state: string;
  phone: string;
  slug: string;
  caption?: string;
};

export function BarbershopPreviewCard({
  name,
  city,
  state,
  phone,
  slug,
  caption = 'Prévia do endereço público',
}: BarbershopPreviewCardProps) {
  const displayName = name.trim() || 'Nome da sua barbearia';
  const displaySlug = slug.trim() || 'sua-barbearia';
  const locationParts = [city.trim(), state.trim()].filter(Boolean);
  const displayLocation =
    locationParts.length > 0 ? locationParts.join(' · ') : 'Cidade · UF';
  const displayPhone = phone.trim() || '(00) 00000-0000';

  return (
    <aside className={styles.previewWrapper} aria-label={caption}>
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

        <div className={styles.identity}>
          <h2 className={!name.trim() ? styles.placeholderText : undefined}>
            {displayName}
          </h2>
          <p className={locationParts.length === 0 ? styles.placeholderText : undefined}>
            {displayLocation}
          </p>
        </div>

        <dl className={styles.metaList}>
          <div>
            <dt>WhatsApp e telefone</dt>
            <dd className={!phone.trim() ? styles.placeholderText : undefined}>
              {displayPhone}
            </dd>
          </div>
          <div>
            <dt>Página pública</dt>
            <dd>Disponível após próximos módulos</dd>
          </div>
        </dl>
      </div>
    </aside>
  );
}
