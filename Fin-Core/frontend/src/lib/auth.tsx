import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { api, setUnauthorizedHandler, TOKEN_KEY } from './api';
import type { AuthUser, LoginResponse } from './types';

const USER_KEY = 'fincore_user';

interface AuthContextValue {
  token: string | null;
  user: AuthUser | null;
  isAuthenticated: boolean;
  loading: boolean;
  login: (username: string, password: string) => Promise<AuthUser>;
  logout: () => void;
  refresh: () => Promise<void>;
}

const AuthContext = createContext<AuthContextValue | null>(null);

function normalizeRole(role: string): string {
  return role.replace(/^ROLE_/i, '').trim().toUpperCase();
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

function redirectToLogin(): void {
  if (typeof window === 'undefined' || window.location.pathname === '/login') {
    return;
  }
  window.location.replace('/login');
}

function readStoredUser(): AuthUser | null {
  try {
    const raw = localStorage.getItem(USER_KEY);
    if (!raw) {
      return null;
    }
    const value: unknown = JSON.parse(raw);
    if (!isRecord(value) || typeof value.username !== 'string' || typeof value.role !== 'string') {
      return null;
    }
    return {
      username: value.username,
      role: normalizeRole(value.role),
      fullName: typeof value.fullName === 'string' ? value.fullName : undefined,
      email: typeof value.email === 'string' ? value.email : undefined,
    };
  } catch {
    return null;
  }
}

function storeUser(user: AuthUser): void {
  localStorage.setItem(USER_KEY, JSON.stringify(user));
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [token, setToken] = useState<string | null>(() => localStorage.getItem(TOKEN_KEY));
  const [user, setUser] = useState<AuthUser | null>(() => readStoredUser());
  const [loading, setLoading] = useState(() => Boolean(localStorage.getItem(TOKEN_KEY)));

  const logout = useCallback(() => {
    localStorage.removeItem(TOKEN_KEY);
    localStorage.removeItem(USER_KEY);
    setToken(null);
    setUser(null);
    setLoading(false);
  }, []);

  useEffect(() => {
    setUnauthorizedHandler(() => {
      logout();
      redirectToLogin();
    });
    return () => setUnauthorizedHandler(null);
  }, [logout]);

  const refresh = useCallback(async () => {
    const currentToken = localStorage.getItem(TOKEN_KEY);
    if (!currentToken) {
      setToken(null);
      setUser(null);
      setLoading(false);
      return;
    }
    setLoading(true);
    try {
      const me = await api.get<AuthUser>('/api/auth/me');
      const nextUser: AuthUser = {
        username: me.username,
        role: normalizeRole(me.role),
        fullName: me.fullName,
        email: me.email,
      };
      setUser(nextUser);
      storeUser(nextUser);
      setToken(currentToken);
    } catch {
      logout();
    } finally {
      setLoading(false);
    }
  }, [logout]);

  useEffect(() => {
    void refresh();
  }, [refresh]);

  const login = useCallback(async (username: string, password: string) => {
    const result = await api.post<LoginResponse>('/api/auth/login', { username, password });
    if (!result.token) {
      throw new Error('The API did not return an access token.');
    }
    localStorage.setItem(TOKEN_KEY, result.token);
    setToken(result.token);
    setLoading(false);

    const basicUser: AuthUser = {
      username: result.username || username,
      role: normalizeRole(result.role || ''),
      fullName: result.username || username,
    };
    let nextUser = basicUser;
    try {
      const me = await api.get<AuthUser>('/api/auth/me');
      nextUser = {
        username: me.username || basicUser.username,
        role: normalizeRole(me.role || basicUser.role),
        fullName: me.fullName || basicUser.username,
        email: me.email,
      };
    } catch {
      if (localStorage.getItem(TOKEN_KEY) !== result.token) {
        throw new Error('Session verification failed. Please sign in again.');
      }
      nextUser = basicUser;
    }
    storeUser(nextUser);
    setUser(nextUser);
    return nextUser;
  }, []);

  const value = useMemo<AuthContextValue>(
    () => ({
      token,
      user,
      isAuthenticated: Boolean(token),
      loading,
      login,
      logout,
      refresh,
    }),
    [token, user, loading, login, logout, refresh],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used inside AuthProvider');
  }
  return context;
}

const ADMIN_ROLES = new Set(['SUPER_ADMIN', 'BANK_ADMIN', 'ADMIN', 'SYSADMIN', 'SUPERADMIN', 'ROOT']);
const FINANCE_ROLES = new Set([
  'SUPER_ADMIN',
  'BANK_ADMIN',
  'BRANCH_MANAGER',
  'FINANCIAL_OFFICER',
  'AUDITOR',
  'ADMIN',
  'SYSADMIN',
  'SUPERADMIN',
  'ROOT',
  'ACCOUNTANT',
  'OPERATIONS',
  'OPERATOR',
  'FINANCE',
  'TELLER',
  'MANAGER',
]);
const RISK_ROLES = new Set([
  'SUPER_ADMIN',
  'BANK_ADMIN',
  'FINANCIAL_OFFICER',
  'AUDITOR',
  'ADMIN',
  'SYSADMIN',
  'SUPERADMIN',
  'ROOT',
  'RISK',
  'RISK_ANALYST',
  'FRAUD',
  'COMPLIANCE',
  'ANALYST',
]);

export type AccessArea =
  | 'dashboard'
  | 'accounts'
  | 'transactions'
  | 'payments'
  | 'ledger'
  | 'reconciliation'
  | 'risk'
  | 'reports'
  | 'admin'
  | 'settings';

export function isAdminRole(role: string | undefined): boolean {
  return ADMIN_ROLES.has(normalizeRole(role ?? ''));
}

export function canAccess(area: AccessArea, role: string | undefined): boolean {
  const normalized = normalizeRole(role ?? '');
  switch (area) {
    case 'dashboard':
    case 'accounts':
    case 'transactions':
    case 'payments':
    case 'settings':
      return normalized.length > 0;
    case 'ledger':
    case 'reconciliation':
    case 'reports':
      return FINANCE_ROLES.has(normalized);
    case 'risk':
      return RISK_ROLES.has(normalized);
    case 'admin':
      return isAdminRole(normalized);
    default:
      return false;
  }
}
