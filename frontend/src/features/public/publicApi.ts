import { requestJson } from '../../shared/api/http';
import type { AccentColorKey } from '../barbershop/accentPalette';
import type { BusinessHourDay } from '../barbershop/barbershopApi';

export type PublicServiceItem = {
  id: string;
  name: string;
  description: string | null;
  durationMinutes: number;
  priceMinor: number;
};

export type PublicBarberItem = {
  id: string;
  name: string;
  roleTitle: string | null;
  bio: string | null;
  allServices: boolean;
  serviceIds: string[];
  usesBarbershopHours: boolean;
  businessHours: BusinessHourDay[];
};

export type PublicBarbershopProfile = {
  name: string;
  slug: string;
  description: string | null;
  addressLine: string | null;
  neighborhood: string | null;
  city: string;
  state: string;
  phone: string;
  instagramHandle: string | null;
  accentColor: AccentColorKey;
  hoursConfigured: boolean;
  businessHours: BusinessHourDay[];
  services: PublicServiceItem[];
  barbers: PublicBarberItem[];
};

export function getPublicBarbershop(slug: string, signal?: AbortSignal) {
  return requestJson<PublicBarbershopProfile>(
    `/api/public/barbershops/${encodeURIComponent(slug)}`,
    {
      signal,
      cache: 'no-store',
    },
  );
}
