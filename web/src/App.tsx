import { Fragment, useEffect, useState, type CSSProperties } from 'react';
import { api, ApiError, errorMessage, savedMe, type Me } from './api';
import { AuthForm } from './components/AuthForm';
import { ResetPasswordForm } from './components/ResetPasswordForm';
import { Splash } from './components/Splash';
import { Icon, icons, Logo, Plus } from './components/Icon';
import { AddRecord } from './components/AddRecord';
import { RecurringPage } from './features/recurring/RecurringPage';
import { ConnectPage, rememberConnect, resumeConnect } from './features/settings/ConnectPage';
import { HomePage } from './features/home/HomePage';
import { ActivityPage } from './features/records/ActivityPage';
import { DuplicatesPage } from './features/review/DuplicatesPage';
import { AccountPage } from './features/account/AccountPage';
import { SettingsPage } from './features/settings/SettingsPage';
import { prefetchStats, StatsPage } from './features/stats/StatsPage';
import { GoalsPage } from './features/goals/GoalsPage';
import { GoalPage } from './features/goals/GoalPage';
import { finished, sendFinished } from './features/start/draft';
import { Start } from './features/start/Start';
import { addMonths, monthStart } from './money';
import { initialNotice, type Notice } from './notice';
import { href, navigate, opened, replaceRoute, useRoute } from './router';
import { t, tx, type Key } from './i18n';
import { LanguagePicker } from './features/settings/LanguageSettings';
import { ToastProvider, useToast } from './toast';
import { useWallet, WalletProvider } from './wallet';

/** The app's name, shown in the sidebar and on the sign-in screen. Also in index.html and the manifest. */
export const appName = 'Save';

/**
 * The introduction page's "Try the demo" opens /app/?demo. Read once when
 * the app loads, then dropped from the address so a reload doesn't start
 * another demo.
 */
const demoRequested = (() => {
  const params = new URLSearchParams(location.search);
  if (!params.has('demo')) return false;
  params.delete('demo');
  const qs = params.toString();
  history.replaceState(null, '', location.pathname + (qs ? `?${qs}` : '') + location.hash);
  return true;
})();

type Session =
  | { status: 'loading'; demo?: boolean }
  | { status: 'signed-out'; notice?: Notice | null }
  | { status: 'signed-in'; me: Me; notice?: string }
  | { status: 'error'; message: string };

export function App() {
  // Whoever was signed in last time opens straight on their wallet (kept on
  // this device, see api.ts) while the server confirms the session.
  const [session, setSession] = useState<Session>(() => {
    const me = savedMe.get();
    return me ? { status: 'signed-in', me } : { status: 'loading' };
  });
  const route = useRoute();

  useEffect(() => {
    api
      .me()
      .then((me) => {
        // Someone else's session (signed in elsewhere): not a glimpse of the last person's wallet.
        if (savedMe.get()?.email !== me.email) savedMe.set(null);
        void enter(me);
        void api.sendUnsent(); // records added while offline last time
      })
      .catch((err) => {
        if (!(err instanceof ApiError && err.status === 401)) {
          // Offline, say: a wallet opened from what was kept stays open.
          setSession((s) => (s.status === 'signed-in' ? s : { status: 'error', message: errorMessage(err) }));
          return;
        }
        // An app asking to connect waits for the user to sign in.
        rememberConnect();
        const connecting = location.hash.startsWith('#/connect?');
        // A demo never connects an app: that would reach outside it.
        if (demoRequested && !connecting) {
          startDemo();
          return;
        }
        setSession({ status: 'signed-out', notice: initialNotice ?? (connecting ? connectNotice() : null) });
      });
  }, []);

  // Remember who is signed in for the next launch; forget them, and what
  // they saw, on signing out or when the session has ended.
  const signedInMe = session.status === 'signed-in' ? session.me : null;
  useEffect(() => {
    if (signedInMe) savedMe.set(signedInMe);
  }, [signedInMe]);
  useEffect(() => {
    if (session.status === 'signed-out') savedMe.set(null);
  }, [session.status]);

  // Signing in with Google comes back to /app/, without the Connect request.
  useEffect(() => {
    if (session.status === 'signed-in') resumeConnect();
  }, [session.status]);

  /** In, with a new wallet set up from what they said before they had one. */
  async function enter(me: Me) {
    if (!me.demo) await sendFinished();
    if (location.hash.startsWith('#/start')) replaceRoute('home');
    setSession((s) => (s.status === 'signed-in' ? { ...s, me } : { status: 'signed-in', me }));
  }

  /** Signs in to a new demo account full of sample data. */
  async function startDemo() {
    setSession({ status: 'loading', demo: true });
    try {
      const me = await api.startDemo();
      navigate('home');
      setSession({ status: 'signed-in', me });
    } catch (err) {
      setSession({ status: 'signed-out', notice: { message: errorMessage(err), ok: false } });
    }
  }

  /** From a demo to an account of one's own. Signing out deletes the demo. */
  async function leaveDemo() {
    await api.signOut();
    navigate('start');
    setSession({ status: 'signed-out' });
  }

  async function signOut() {
    await api.signOut();
    signedOut();
  }

  function signedOut(notice?: Notice) {
    navigate('home'); // the next person to sign in starts at Home
    setSession({ status: 'signed-out', notice });
  }

  // The emailed reset link, whether or not this browser is signed in.
  if (route.page === 'reset' && (session.status === 'signed-in' || session.status === 'signed-out')) {
    return (
      <main className="splash">
        <div className="auth">
          <div className="auth-brand">
            <Logo />
            <span className="auth-name">{appName}</span>
          </div>
          <ResetPasswordForm
            token={route.params.get('token') ?? ''}
            onDone={(me) => {
              // Off the reset page, without leaving the used link in the history.
              replaceRoute('home');
              setSession({ status: 'signed-in', me, notice: t('Your new password is saved.') });
            }}
            onCancel={() => replaceRoute('home')}
          />
        </div>
      </main>
    );
  }
  if (session.status === 'signed-in' && route.page === 'connect') {
    return (
      <main className="splash">
        <div className="auth">
          <div className="auth-brand">
            <Logo />
            <span className="auth-name">{appName}</span>
          </div>
          <ConnectPage route={route} email={session.me.email} />
        </div>
      </main>
    );
  }
  if (session.status === 'signed-in') {
    return (
      <ToastProvider>
        {/* Another account (from a session started elsewhere) starts afresh. */}
        <WalletProvider key={session.me.email} me={session.me}>
          <Shell
            me={session.me}
            notice={session.notice}
            onSignOut={signOut}
            onCreateAccount={leaveDemo}
            onDeleted={() => signedOut({ message: t('Your account and everything in it were deleted.'), ok: true })}
          />
        </WalletProvider>
      </ToastProvider>
    );
  }
  if (session.status === 'loading') return <Splash label={session.demo ? t('Setting up your demo…') : undefined} />;
  if (session.status === 'signed-out' && route.page === 'start') {
    return <Start route={route} onDone={finished.set} signUp={<AuthForm mode="sign-up" onSignedIn={enter} />} />;
  }
  return (
    <main className="splash">
      {session.status === 'error' && (
        <p role="alert" className="error">
          {t('Could not reach the server: {error}', { error: session.message })}
        </p>
      )}
      {session.status === 'signed-out' && (
        <div className="auth">
          <div className="auth-brand">
            <Logo />
            <span className="auth-name">{appName}</span>
          </div>
          <AuthForm
            key={session.notice?.message}
            notice={session.notice}
            onSignedIn={enter}
            onDemo={startDemo}
            onNew={() => navigate('start')}
          />
          <LanguagePicker />
        </div>
      )}
    </main>
  );
}

const connectNotice = (): Notice => ({ message: t('Sign in to connect an app such as Claude to Save.'), ok: true });

/** The notice the app opened with is shown once, not on every sign-in. */
let noticeShown = false;

// The tabs, and on wide screens Settings under them (on phones it's at the
// top of Home). Their pages keep the names they had (records, stats), so
// links, widgets (android/…/widget) and bookmarks still open them.
const pages: { page: string; label: Key; icon: string; on?: string }[] = [
  { page: 'home', label: 'Home', icon: icons.home, on: icons.homeOn },
  { page: 'records', label: 'Activity', icon: icons.records },
  { page: 'stats', label: 'Insights', icon: icons.stats },
  { page: 'goals', label: 'Goals', icon: icons.goals, on: icons.goalsOn },
  { page: 'settings', label: 'Settings', icon: icons.settings },
];

/** Asks ahead for what Home, Activity and Insights open on. */
function prefetchPages() {
  const month = monthStart(new Date());
  const thisMonth = { from: month, to: addMonths(month, 1) };
  api.prefetch.transactions(thisMonth);
  api.prefetch.transactions({ ...thisMonth, status: 'confirmed' });
  api.prefetch.transactions({ status: 'review' });
  api.prefetch.budgets();
  api.prefetch.recurring();
  api.prefetch.upcoming();
  api.prefetch.tags();
  api.prefetch.worth();
  api.prefetch.plan();
  prefetchStats();
}

function Shell({
  me,
  notice,
  onSignOut,
  onCreateAccount,
  onDeleted,
}: {
  me: Me;
  /** Shown once as a toast, e.g. after a new password is saved. */
  notice?: string;
  onSignOut: () => void;
  onCreateAccount: () => void;
  onDeleted: () => void;
}) {
  const route = useRoute();
  const w = useWallet();
  const toast = useToast();
  // e.g. "Your email address is confirmed" after opening the emailed link.
  useEffect(() => {
    if (initialNotice && !noticeShown) toast(initialNotice.message);
    noticeShown = true;
  }, [toast]);
  useEffect(() => {
    if (notice) toast(notice);
  }, [notice, toast]);
  const [adding, setAdding] = useState(false);
  // Bumped after adding a record, so the page reloads its data.
  const [version, setVersion] = useState(0);
  const { refresh } = w;
  const current = pages.some((p) => p.page === route.page) || route.page in opened ? route.page : 'home';
  const navPage = opened[current] ?? current;

  // #/add opens the record sheet, e.g. from a link or a bookmark.
  useEffect(() => {
    if (route.page !== 'add') return;
    history.replaceState(null, '', href('home'));
    setAdding(true);
  }, [route]);

  // Payments arrive while the app is open: reload balances and the review
  // count on every page change and whenever the app comes back into view.
  useEffect(() => {
    refresh();
  }, [route.page, refresh]);
  // Once the page is drawn, what the other pages open on loads in the
  // background, so moving between them is instant. What's already been seen
  // since the last change isn't asked for again.
  useEffect(() => {
    const id = setTimeout(prefetchPages, 500);
    return () => clearTimeout(id);
  }, [route.page]);
  useEffect(() => {
    const onVisible = () => {
      if (document.visibilityState !== 'visible') return;
      refresh();
      void api.sendUnsent();
    };
    document.addEventListener('visibilitychange', onVisible);
    return () => document.removeEventListener('visibilitychange', onVisible);
  }, [refresh]);
  // Back online: send the records added meanwhile, and catch up.
  useEffect(() => {
    const onOnline = () => {
      void api.sendUnsent();
      refresh();
    };
    window.addEventListener('online', onOnline);
    return () => window.removeEventListener('online', onOnline);
  }, [refresh]);

  const [startError, setStartError] = useState('');
  // Signed up without the first screens (from an app asking to connect, say): they come now.
  if (w.settings.currency_chosen === false && !me.demo) {
    const act = async (what: Promise<unknown>) => {
      try {
        await what;
        await refresh();
        replaceRoute('home');
      } catch (err) {
        setStartError(errorMessage(err));
      }
    };
    return (
      <Start
        route={route}
        currency={w.settings.currency}
        error={startError}
        onDone={(s) => act(api.start(s))}
        onSkip={(currency) => act(api.updateSettings({ ...w.settings, currency }))}
      />
    );
  }

  let page;
  switch (current) {
    // Activity: what's waiting for a check, then every record.
    case 'records':
    case 'review':
      page = <ActivityPage route={route} />;
      break;
    case 'duplicates':
      page = <DuplicatesPage />;
      break;
    case 'stats':
      page = <StatsPage route={route} />;
      break;
    case 'recurring':
    case 'upcoming':
      page = <RecurringPage route={route} />;
      break;
    case 'account':
      page = <AccountPage route={route} />;
      break;
    case 'goals':
      page = <GoalsPage route={route} />;
      break;
    case 'goal':
      page = <GoalPage route={route} />;
      break;
    case 'settings':
      page = <SettingsPage route={route} me={me} onSignOut={onSignOut} onDeleted={onDeleted} />;
      break;
    default:
      page = <HomePage onAdd={() => setAdding(true)} />;
  }

  return (
    <div className="shell">
      <nav className="nav" aria-label={t('Main')}>
        <a className="nav-brand" href={href('home')}>
          <Logo />
          {appName}
        </a>
        <div className="nav-links" style={{ '--tab': pages.findIndex((p) => p.page === navPage) } as CSSProperties}>
          {pages.map((p, i) => (
            <Fragment key={p.page}>
              {i === 2 && (
                <button type="button" className="nav-add-center" aria-label={t('Add record')} onClick={() => setAdding(true)}>
                  <Plus />
                </button>
              )}
              <a
                href={href(p.page)}
                className={['nav-link', navPage === p.page ? 'on' : '', p.page === 'settings' ? 'wide-only' : ''].filter(Boolean).join(' ')}
                aria-current={navPage === p.page ? 'page' : undefined}
              >
                <Icon d={(navPage === p.page && p.on) || p.icon} className={navPage === p.page && p.on ? 'nav-icon filled' : 'nav-icon'} />
                <span>{t(p.label)}</span>
                {p.page === 'records' && w.review_count > 0 && (
                  <span className="count" aria-label={t('{n} to review', { n: w.review_count })}>
                    {w.review_count}
                  </span>
                )}
              </a>
            </Fragment>
          ))}
        </div>
        <span className="nav-foot">
          <span className="ellipsis grow" title={me.demo ? undefined : me.email}>
            {me.demo ? t('Demo') : me.email}
          </span>
        </span>
      </nav>
      <main className="page" key={`${route.page}-${version}`}>
        {me.demo && <DemoBanner onCreateAccount={onCreateAccount} />}
        {me.confirm_email && <ConfirmEmail email={me.email} />}
        <div className="page-body">
          {/* On wide screens, at the top right of every page; on phones search is Home's and Activity's, and adding is among the tabs. */}
          <div className="page-tools">
            {navPage !== 'records' && (
              <a className="round" href={href('records', { search: 1 })} aria-label={t('Search records')}>
                <Icon d={icons.search} />
              </a>
            )}
            <button type="button" className="new-record" aria-label={t('Add record')} onClick={() => setAdding(true)}>
              <Plus /> {t('New record')}
            </button>
          </div>
          <div className="page-content">{page}</div>
        </div>
      </main>
      {adding && <AddRecord onClose={() => setAdding(false)} onSaved={() => setVersion((v) => v + 1)} />}
    </div>
  );
}

/** In a demo: what this is, and the way to an account of one's own. */
function DemoBanner({ onCreateAccount }: { onCreateAccount: () => void }) {
  return (
    <div className="notice demo-banner" role="note">
      <span className="grow">
        <strong>{t('This is a demo with sample data.')}</strong>{' '}
        {t('It’s deleted within a day.')}
      </span>
      <button type="button" className="secondary" onClick={onCreateAccount}>
        {t('Create your account')}
      </button>
    </div>
  );
}

/** A reminder to open the link we emailed, with a way to send it again. */
function ConfirmEmail({ email }: { email: string }) {
  const [state, setState] = useState<'idle' | 'sending' | 'sent' | string>('idle');
  async function resend() {
    setState('sending');
    try {
      await api.resendConfirmation();
      setState('sent');
    } catch (err) {
      setState(errorMessage(err));
    }
  }
  return (
    <div className="notice confirm-email">
      <Icon d={icons.mail} className="inline-icon" />
      <span className="grow">
        {state === 'sent'
          ? tx('Sent. Check your inbox at {email}.', { email: <strong>{email}</strong> })
          : tx('Confirm your email: open the link we sent to {email}.', { email: <strong>{email}</strong> })}
        {state !== 'idle' && state !== 'sending' && state !== 'sent' && <span className="error block small">{state}</span>}
      </span>
      {state !== 'sent' && (
        <button type="button" className="link" disabled={state === 'sending'} onClick={resend}>
          {t('Send again')}
        </button>
      )}
    </div>
  );
}
