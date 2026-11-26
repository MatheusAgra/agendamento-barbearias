export type AccentColorKey =
  | 'cobalt'
  | 'emerald'
  | 'amber'
  | 'copper'
  | 'crimson'
  | 'violet';

export type AccentPaletteOption = {
  key: AccentColorKey;
  hex: string;
  hover: string;
  label: string;
};

export const DEFAULT_ACCENT_COLOR: AccentColorKey = 'cobalt';

export const ACCENT_ON_COLOR = '#101113';

export const ACCENT_PALETTE: readonly AccentPaletteOption[] = [
  {
    key: 'cobalt',
    hex: '#A5B8FF',
    hover: '#B7C6FF',
    label: 'Azul cobalto',
  },
  {
    key: 'emerald',
    hex: '#7EE0A3',
    hover: '#96E8B5',
    label: 'Verde esmeralda',
  },
  {
    key: 'amber',
    hex: '#F2C96B',
    hover: '#F6D68A',
    label: 'Âmbar dourado',
  },
  {
    key: 'copper',
    hex: '#F0A678',
    hover: '#F5B993',
    label: 'Cobre clássico',
  },
  {
    key: 'crimson',
    hex: '#FF9BA8',
    hover: '#FFB0BA',
    label: 'Vinho suave',
  },
  {
    key: 'violet',
    hex: '#C6B3FF',
    hover: '#D5C6FF',
    label: 'Violeta grafite',
  },
] as const;

export function resolveAccentColor(
  key?: string | null,
): AccentPaletteOption {
  const match = ACCENT_PALETTE.find((item) => item.key === key);
  return match ?? ACCENT_PALETTE[0];
}
