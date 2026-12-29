// A short message after an action ("Saved"), shown for a moment at the
// bottom of the screen. Call useToast()("Saved") from anywhere in the app,
// or useToast()("Saved", { label: 'Undo', run }) to offer a way back.
import { createContext, useCallback, useContext, useEffect, useRef, useState, useSyncExternalStore, type ReactNode, type RefObject } from 'react';
import { createPortal } from 'react-dom';
import { still } from './motion';

export interface ToastAction {
  label: string;
  run: () => void;
}

type Show = (message: string, action?: ToastAction) => void;

const Ctx = createContext<Show>(() => {});

// A toast with an action stays longer, so there's time to reach it.
const SHORT = 2400; // ms
const LONG = 6000; // ms
const GOING = 160; // ms, as .toast.going takes

// A flow (components/Flow.tsx) covers the page and everything on it, so what's
// said while one is open is said inside it.
let hosts: HTMLElement[] = [];
const watching = new Set<() => void>();
function setHosts(next: HTMLElement[]) {
  hosts = next;
  watching.forEach((f) => f());
}
export function useToastHost(ref: RefObject<HTMLElement | null>) {
  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    setHosts([...hosts, el]);
    return () => setHosts(hosts.filter((h) => h !== el));
  }, [ref]);
}
const watch = (f: () => void) => {
  watching.add(f);
  return () => watching.delete(f);
};

export function ToastProvider({ children }: { children: ReactNode }) {
  const [toast, setToast] = useState<{ message: string; action?: ToastAction; n: number; going?: boolean }>({ message: '', n: 0 });
  const timer = useRef<number>(undefined);
  // Back down, then gone.
  const hide = useCallback(() => {
    window.clearTimeout(timer.current);
    setToast((t) => ({ ...t, going: true }));
    timer.current = window.setTimeout(() => setToast((t) => ({ message: '', n: t.n })), still() ? 0 : GOING);
  }, []);
  const show = useCallback<Show>((message, action) => {
    window.clearTimeout(timer.current);
    setToast((t) => ({ message, action, n: t.n + 1 }));
    timer.current = window.setTimeout(hide, action ? LONG : SHORT);
  }, [hide]);
  const { message, action, n, going } = toast;
  const host = useSyncExternalStore(watch, () => hosts[hosts.length - 1]);
  return (
    <Ctx.Provider value={show}>
      {children}
      {within(
        <div className={going ? 'toast going' : 'toast'} aria-live="polite" key={n}>
          {message}
          {message && action && (
            <button
              type="button"
              className="toast-action"
              onClick={() => {
                hide();
                action.run();
              }}
            >
              {action.label}
            </button>
          )}
        </div>,
        host,
      )}
    </Ctx.Provider>
  );
}

const within = (toast: ReactNode, host?: HTMLElement) => (host ? createPortal(toast, host) : toast);

export function useToast() {
  return useContext(Ctx);
}
