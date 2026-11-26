export interface Money {
  currency: string;
  amountMinor: number;
}

export interface OverviewData {
  asOf: string;
  businessDate: string;
  currency: string;
  monthlyRecurringRevenueMinor: number;
  activeBarbershops: number;
  activeSubscriptions: number;
  overdueAmountMinor: number;
  overdueCount: number;
  revenueChangePercent: number | null;
  barbershopChange: number | null;
  history: Array<{ month: string; amountMinor: number | null }>;
  dailyHistory: Array<{ date: string; amountMinor: number }>;
  overdueInvoices: Array<{
    id: string;
    barbershopId: string;
    barbershopName: string;
    amountMinor: number;
    dueDate: string;
    daysOverdue: number;
  }>;
}

export interface BarbershopRow {
  id: string;
  name: string;
  city: string | null;
  state: string | null;
  status: 'active' | 'suspended' | 'closed';
  planName: string | null;
  subscriptionStatus: 'active' | 'pending' | 'cancelled' | null;
  nextDueDate: string | null;
  amountMinor: number | null;
  hasOverdueInvoice: boolean;
}

export interface BarbershopPage {
  items: BarbershopRow[];
  total: number;
  page: number;
  size: number;
}

export type BarbershopFilter = 'all' | 'active' | 'overdue' | 'cancelled';
