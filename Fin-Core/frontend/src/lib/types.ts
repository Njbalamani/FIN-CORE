export interface AuthUser {
  username: string;
  role: string;
  fullName?: string;
  email?: string;
}

export interface LoginResponse {
  token: string;
  tokenType: string;
  expiresInSeconds: number;
  username: string;
  role: string;
}

export interface Analytics {
  totalTransactionVolume: number;
  deposits: number;
  withdrawals: number;
  transferVolume: number;
  failedTransactionVolume: number;
  ledgerDebits: number;
  ledgerCredits: number;
  activeAccounts: number;
  totalAccountBalance: number;
  reconciliationStatus: string;
  openRiskCases: number;
  avgRiskScore: number;
  byType: Array<{ type: string; total: number }>;
  monthlyTrends: Array<{ period: string; total: number }>;
}

export interface Account {
  id: string | number;
  accountNumber: string;
  accountType: string;
  status: string;
  currency: string;
  balance: number;
  availableBalance: number;
  dailyLimit: number;
  monthlyLimit: number;
  branchCode: string;
  openedAt: string;
  customerCode: string;
}

export interface Transaction {
  id: string | number;
  reference: string;
  type: string;
  status: string;
  amount: number;
  fee: number;
  currency: string;
  description: string;
  sourceAccountNumber: string;
  targetAccountNumber: string;
  createdAt: string;
  postedAt?: string;
}

export interface Payment {
  id: string | number;
  reference: string;
  type?: string;
  status: string;
  amount: number;
  fee?: number;
  currency: string;
  description?: string;
  sourceAccountNumber: string;
  targetAccountNumber: string;
  method?: string;
  createdAt: string;
  postedAt?: string;
}

export interface LedgerAccount {
  code: string;
  name: string;
  type: string;
  normalBalance: string;
  currency: string;
  active: boolean;
}

export interface TrialBalanceRow {
  debits: number;
  credits: number;
  net: number;
}

export type TrialBalance = Record<string, TrialBalanceRow>;

export interface LedgerEntry {
  id?: string | number;
  reference?: string;
  accountCode?: string;
  accountName?: string;
  debit?: number;
  credit?: number;
  amount?: number;
  side?: string;
  direction?: string;
  description?: string;
  date?: string;
  createdAt?: string;
  postedAt?: string;
  currency?: string;
  status?: string;
}

export interface ReconciliationEntry {
  id?: string | number;
  entryId?: string | number;
  reference?: string;
  accountNumber?: string;
  amount?: number;
  status?: string;
  side?: string;
  direction?: string;
  description?: string;
  date?: string;
  createdAt?: string;
  matched?: boolean;
  reason?: string;
  notes?: string;
}

export interface ReconciliationRun {
  id: string | number;
  status: string;
  matchedCount: number;
  unmatchedCount: number;
  entries: ReconciliationEntry[];
  from?: string;
  to?: string;
  notes?: string;
  createdAt?: string;
  runAt?: string;
}

export interface RiskAssessment {
  id: string | number;
  score?: number;
  riskScore?: number;
  level?: string;
  severity?: string;
  type?: string;
  assessmentType?: string;
  customerCode?: string;
  accountNumber?: string;
  entityId?: string;
  reference?: string;
  transaction?: { reference?: string };
  indicators?: string;
  description?: string;
  reason?: string;
  recommendation?: string;
  status?: string;
  createdAt?: string;
  modelVersion?: string;
}

export interface RiskCase {
  id: string | number;
  caseNumber?: string;
  status: string;
  severity?: string;
  score?: number;
  riskScore?: number;
  assignedTo?: string;
  subject?: string;
  customerCode?: string;
  accountNumber?: string;
  description?: string;
  notes?: string;
  resolution?: string;
  openedAt?: string;
  createdAt?: string;
  updatedAt?: string;
}

export interface AdminUser {
  id: string | number;
  username: string;
  fullName?: string;
  email?: string;
  role: string;
  active?: boolean;
  enabled?: boolean;
  createdAt?: string;
  lastLoginAt?: string;
}

export interface AuditEntry {
  id?: string | number;
  timestamp?: string;
  createdAt?: string;
  actor?: string;
  username?: string;
  action?: string;
  event?: string;
  resource?: string;
  details?: unknown;
  ipAddress?: string;
  status?: string;
}

export interface IntegrityReport {
  valid?: boolean;
  healthy?: boolean;
  status?: string;
  message?: string;
  checksum?: string;
  lastCheckedAt?: string;
  violations?: number;
  details?: string;
}

export interface AppNotification {
  id: string | number;
  title: string;
  message?: string;
  read?: boolean;
  type?: string;
  createdAt?: string;
}

export interface Customer {
  id: string | number;
  customerCode?: string;
  fullName?: string;
  name?: string;
  email?: string;
  status?: string;
  createdAt?: string;
}

export interface StatementEntry {
  id?: string | number;
  reference?: string;
  date?: string;
  postedAt?: string;
  createdAt?: string;
  description?: string;
  type?: string;
  amount?: number;
  debit?: number;
  credit?: number;
  balance?: number;
  currency?: string;
}

export interface StatementReport {
  accountNumber?: string;
  currency?: string;
  openingBalance?: number;
  closingBalance?: number;
  entries?: StatementEntry[];
  transactions?: StatementEntry[];
  from?: string;
  to?: string;
}

export type StatementResponse = StatementReport | StatementEntry[];
