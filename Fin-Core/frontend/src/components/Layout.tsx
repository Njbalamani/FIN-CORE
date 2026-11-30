import { useEffect, useMemo, useRef, useState, type FormEvent } from 'react';
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { API_BASE_URL, api, errorMessage } from '../lib/api';
import { canAccess, useAuth, type AccessArea } from '../lib/auth';
import { formatDateTime, initials } from '../lib/format';
import type { AppNotification } from '../lib/types';
import { useApi } from '../lib/useApi';
import { Icon, type IconName } from './icons';
import { Alert } from './ui';

interface NavItem {
  to: string;
  label: string;
  icon: IconName;
  area: AccessArea;
}

interface SearchRoute {
  path: string;
  label: string;
  keywords: string[];
  area: AccessArea;
}

const MOBILE_NAV_QUERY = '(max-width: 820px)';

const primaryNav: NavItem[] = [
  { to: '/dashboard', label: 'Overview', icon: 'dashboard', area: 'dashboard' },
  { to: '/accounts', label: 'Accounts', icon: 'accounts', area: 'accounts' },
  { to: '/transactions', label: 'Transactions', icon: 'transactions', area: 'transactions' },
  { to: '/payments', label: 'Payments', icon: 'payments', area: 'payments' },
];

const controlNav: NavItem[] = [
  { to: '/ledger', label: 'Ledger', icon: 'ledger', area: 'ledger' },
  { to: '/reconciliation', label: 'Reconciliation', icon: 'reconciliation', area: 'reconciliation' },
  { to: '/reports', label: 'Reports', icon: 'reports', area: 'reports' },
  { to: '/risk', label: 'Fraud Monitoring', icon: 'risk', area: 'risk' },
  { to: '/admin', label: 'Administration', icon: 'admin', area: 'admin' },
];

const settingsNav: NavItem[] = [
  { to: '/settings', label: 'Settings', icon: 'settings', area: 'settings' },
];

const pageTitles: Record<string, string> = {
  '/dashboard': 'Overview',
  '/accounts': 'Account Management',
  '/transactions': 'Transaction Center',
  '/payments': 'Payment Management',
  '/ledger': 'Ledger Management',
  '/reconciliation': 'Reconciliation',
  '/risk': 'Fraud Monitoring',
  '/reports': 'Financial Reports',
  '/admin': 'Administration',
  '/settings': 'Settings',
};

const searchRoutes: SearchRoute[] = [
  { path: '/dashboard', label: 'Overview', keywords: ['dashboard', 'overview', 'home'], area: 'dashboard' },
  { path: '/accounts', label: 'Accounts', keywords: ['account', 'accounts', 'balance', 'statement'], area: 'accounts' },
  { path: '/transactions', label: 'Transactions', keywords: ['transaction', 'transactions', 'deposit', 'withdraw', 'transfer'], area: 'transactions' },
  { path: '/payments', label: 'Payments', keywords: ['payment', 'payments', 'pay'], area: 'payments' },
  { path: '/ledger', label: 'Ledger', keywords: ['ledger', 'gl', 'trial'], area: 'ledger' },
  { path: '/reconciliation', label: 'Reconciliation', keywords: ['reconcile', 'reconciliation', 'unmatched'], area: 'reconciliation' },
  { path: '/risk', label: 'Fraud Monitoring', keywords: ['risk', 'fraud', 'case'], area: 'risk' },
  { path: '/reports', label: 'Reports', keywords: ['report', 'reports', 'statement'], area: 'reports' },
  { path: '/admin', label: 'Administration', keywords: ['admin', 'user', 'users', 'audit'], area: 'admin' },
  { path: '/settings', label: 'Settings', keywords: ['settings', 'profile'], area: 'settings' },
];

function matchesMobileNav(): boolean {
  return typeof window !== 'undefined' && typeof window.matchMedia === 'function' && window.matchMedia(MOBILE_NAV_QUERY).matches;
}

function findQuickSearchRoute(query: string, role: string | undefined): SearchRoute | null {
  const normalized = query.trim().toLowerCase();
  if (!normalized) {
    return null;
  }
  const routes = searchRoutes.filter((route) => canAccess(route.area, role));
  const label = (route: SearchRoute) => route.label.toLowerCase();
  return routes.find((route) => label(route) === normalized)
    ?? routes.find((route) => label(route).startsWith(normalized))
    ?? routes.find((route) => route.keywords.some((keyword) => keyword === normalized))
    ?? routes.find((route) => route.keywords.some((keyword) => keyword.startsWith(normalized)))
    ?? routes.find((route) => label(route).includes(normalized))
    ?? routes.find((route) => route.keywords.some((keyword) => keyword.includes(normalized) || normalized.includes(keyword)))
    ?? null;
}

function NavSection({
  label,
  items,
  role,
  onNavigate,
}: {
  label: string;
  items: NavItem[];
  role: string | undefined;
  onNavigate: () => void;
}) {
  const visible = items.filter((item) => canAccess(item.area, role));
  if (visible.length === 0) {
    return null;
  }
  return (
    <div className="nav-section">
      <span className="nav-section__label">{label}</span>
      <nav>
        {visible.map((item) => (
          <NavLink
            key={item.to}
            to={item.to}
            end={item.to === '/dashboard'}
            onClick={onNavigate}
            className={({ isActive }) => `nav-link ${isActive ? 'nav-link--active' : ''}`.trim()}
          >
            <Icon name={item.icon} size={18} />
            <span>{item.label}</span>
            <Icon name="chevron" size={14} className="nav-link__chevron" />
          </NavLink>
        ))}
      </nav>
    </div>
  );
}

export function Layout() {
  const { user, logout } = useAuth();
  const location = useLocation();
  const navigate = useNavigate();
  const [mobileOpen, setMobileOpen] = useState(false);
  const [isMobileNav, setIsMobileNav] = useState(matchesMobileNav);
  const [notificationsOpen, setNotificationsOpen] = useState(false);
  const [quickSearch, setQuickSearch] = useState('');
  const [quickSearchError, setQuickSearchError] = useState<string | null>(null);
  const [noticeError, setNoticeError] = useState<string | null>(null);
  const searchRef = useRef<HTMLInputElement>(null);
  const menuButtonRef = useRef<HTMLButtonElement>(null);
  const sidebarCloseRef = useRef<HTMLButtonElement>(null);
  const notifications = useApi<AppNotification[]>('/api/notifications');

  useEffect(() => {
    setMobileOpen(false);
    setNotificationsOpen(false);
    document.title = `${pageTitles[location.pathname] ?? 'Workspace'} | FinCore`;
  }, [location.pathname]);

  useEffect(() => {
    if (!matchesMobileNav()) {
      return;
    }
    const media = window.matchMedia(MOBILE_NAV_QUERY);
    const handleChange = () => {
      setIsMobileNav(media.matches);
      if (!media.matches) {
        setMobileOpen(false);
      }
    };
    media.addEventListener('change', handleChange);
    return () => media.removeEventListener('change', handleChange);
  }, []);

  useEffect(() => {
    if (isMobileNav && mobileOpen) {
      sidebarCloseRef.current?.focus();
    }
  }, [isMobileNav, mobileOpen]);

  function closeMobileSidebar(restoreFocus = false) {
    setMobileOpen(false);
    if (restoreFocus) {
      menuButtonRef.current?.focus();
    }
  }

  useEffect(() => {
    function handleKeyDown(event: KeyboardEvent) {
      const target = event.target as HTMLElement | null;
      const isTyping = target !== null && ['INPUT', 'TEXTAREA', 'SELECT'].includes(target.tagName);
      if (event.key === '/' && !isTyping) {
        event.preventDefault();
        searchRef.current?.focus();
      }
      if (event.key === 'Escape') {
        if (isMobileNav && mobileOpen) {
          event.preventDefault();
          closeMobileSidebar(true);
        }
        setNotificationsOpen(false);
        if (document.activeElement === searchRef.current) {
          searchRef.current?.blur();
        }
      }
    }
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isMobileNav, mobileOpen]);

  const unreadCount = useMemo(
    () => (notifications.data ?? []).filter((item) => !item.read).length,
    [notifications.data],
  );

  const displayName = user?.fullName || user?.username || 'Financial User';
  const sidebarHidden = isMobileNav && !mobileOpen;

  function runQuickSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const query = quickSearch.trim();
    if (!query) {
      return;
    }
    const match = findQuickSearchRoute(query, user?.role);
    if (!match) {
      setQuickSearchError(`No workspace match for “${query}”.`);
      return;
    }
    setQuickSearchError(null);
    setQuickSearch('');
    navigate(match.path);
  }

  async function markNotificationRead(id: string | number) {
    setNoticeError(null);
    try {
      await api.post(`/api/notifications/${encodeURIComponent(String(id))}/read`, {});
      notifications.refresh();
    } catch (error) {
      setNoticeError(errorMessage(error));
    }
  }

  return (
    <>
      <a className="skip-link" href="#main-content">Skip to main content</a>
      <div className="app-shell">
      {isMobileNav && mobileOpen && (
        <button className="sidebar-scrim" aria-label="Close navigation" onClick={() => closeMobileSidebar(true)} />
      )}
      <aside
        id="app-sidebar"
        className={`sidebar ${mobileOpen ? 'sidebar--open' : ''}`}
        aria-label="Main navigation"
        aria-hidden={sidebarHidden ? true : undefined}
        inert={sidebarHidden ? true : undefined}
      >
        <div className="sidebar__brand">
          <Link to="/dashboard" className="brand">
            <span className="brand__mark">F</span>
            <span>
              <strong>FinCore</strong>
              <small>Financial Command</small>
            </span>
          </Link>
          <button
            ref={sidebarCloseRef}
            className="icon-button sidebar__close"
            type="button"
            onClick={() => closeMobileSidebar(true)}
            aria-label="Close navigation"
          >
            <Icon name="close" size={18} />
          </button>
        </div>

        <div className="sidebar__scroll">
          <NavSection label="Workspace" items={primaryNav} role={user?.role} onNavigate={() => closeMobileSidebar(true)} />
          <NavSection label="Control" items={controlNav} role={user?.role} onNavigate={() => closeMobileSidebar(true)} />
          <NavSection
            label="Preferences"
            items={settingsNav}
            role={user?.role}
            onNavigate={() => closeMobileSidebar(true)}
          />
        </div>

        <div className="sidebar__footer">
          <div className="sidebar__status">
            <span className="status-dot" />
            <div>
              <strong>Core systems online</strong>
              <small>Secure API session</small>
            </div>
          </div>
          <button className="sidebar__logout" onClick={logout} type="button">
            <Icon name="logout" size={17} />
            <span>Sign out</span>
          </button>
        </div>
      </aside>

      <div className="app-main">
        <header className="topbar">
          <div className="topbar__left">
            <button
              ref={menuButtonRef}
              className="icon-button topbar__menu"
              type="button"
              onClick={() => setMobileOpen(true)}
              aria-label="Open navigation"
              aria-controls="app-sidebar"
              aria-expanded={isMobileNav ? mobileOpen : undefined}
            >
              <Icon name="menu" size={20} />
            </button>
            <div>
              <span className="topbar__eyebrow">FinCore Console</span>
              <h2>{pageTitles[location.pathname] ?? 'Workspace'}</h2>
            </div>
          </div>
          <div className="topbar__right">
            <div className="quick-search-wrap">
              <form className="quick-search" role="search" onSubmit={runQuickSearch}>
                <Icon name="search" size={16} />
                <input
                  ref={searchRef}
                  value={quickSearch}
                  onChange={(event) => {
                    setQuickSearch(event.target.value);
                    setQuickSearchError(null);
                  }}
                  placeholder="Search workspace"
                  aria-label="Search workspace"
                  aria-invalid={Boolean(quickSearchError)}
                  aria-describedby={quickSearchError ? 'quick-search-feedback' : undefined}
                />
                <kbd>/</kbd>
              </form>
              {quickSearchError && (
                <span id="quick-search-feedback" className="quick-search__feedback" role="status">
                  {quickSearchError}
                </span>
              )}
            </div>
            <div className="notifications">
              <button
                className="icon-button notifications__trigger"
                onClick={() => setNotificationsOpen((open) => !open)}
                aria-label="Notifications"
                aria-expanded={notificationsOpen}
              >
                <Icon name="bell" size={19} />
                {unreadCount > 0 && <span className="notification-dot">{unreadCount > 9 ? '9+' : unreadCount}</span>}
              </button>
              {notificationsOpen && (
                <div className="notifications__panel">
                  <div className="notifications__header">
                    <strong>Notifications</strong>
                    <span>{unreadCount} unread</span>
                  </div>
                  {noticeError && <Alert kind="error">{noticeError}</Alert>}
                  <div className="notifications__list">
                    {(notifications.data ?? []).length === 0 && (
                      <p className="notifications__empty">
                        {notifications.loading ? 'Loading notifications…' : 'You are all caught up.'}
                      </p>
                    )}
                    {(notifications.data ?? []).slice(0, 8).map((notification) => (
                      <button
                        key={notification.id}
                        type="button"
                        onClick={() => {
                          if (!notification.read) {
                            void markNotificationRead(notification.id);
                          }
                        }}
                        className={`notification-item ${notification.read ? '' : 'notification-item--unread'}`.trim()}
                      >
                        <span className="notification-item__title">{notification.title}</span>
                        {notification.message && <span className="notification-item__message">{notification.message}</span>}
                        <span className="notification-item__time">{formatDateTime(notification.createdAt)}</span>
                      </button>
                    ))}
                  </div>
                </div>
              )}
            </div>
            <Link to="/settings" className="profile-chip">
              <span className="avatar">{initials(displayName)}</span>
              <span className="profile-chip__text">
                <strong>{displayName}</strong>
                <small>{user?.role || 'Authenticated'}</small>
              </span>
            </Link>
          </div>
        </header>

        <main id="main-content" className="content">
          <div className="content__ambient" aria-hidden="true" />
          <div className="content__inner">
            <Outlet />
          </div>
        </main>
      </div>
      </div>
    </>
  );
}

export function apiOriginLabel(): string {
  try {
    return new URL(API_BASE_URL).host;
  } catch {
    return API_BASE_URL;
  }
}
