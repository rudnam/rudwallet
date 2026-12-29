// One thing at a time, over the page: a payment, payday, adding a record. A
// phone's whole screen, a panel in the middle of a wide one. What it says is
// in the middle, and what to press stays at the bottom, in the thumb's reach.
import { useCallback, useEffect, useRef, useState, type ReactNode } from 'react';
import { t } from '../i18n';
import { still } from '../motion';
import { useToastHost } from '../toast';
import { Icon, icons } from './Icon';

interface LayoutProps {
  /** In the middle at the top: a few words, or what to choose between. */
  head?: ReactNode;
  /** At the top right: one round button, or a word. */
  action?: ReactNode;
  /** A step back, where there is one. */
  onBack?: () => void;
  onClose?: () => void;
  /** At the top left, where there's nowhere to go back to. */
  lead?: ReactNode;
  /** The buttons at the bottom. */
  foot?: ReactNode;
  /** Under the buttons, edge to edge: the number pad. */
  pad?: ReactNode;
  children: ReactNode;
}

/** What a flow looks like, without what makes it one: the first screens (features/start) are a page. */
export function FlowLayout({ head, action, onBack, onClose, lead, foot, pad, children }: LayoutProps) {
  return (
    <>
      <div className="flow-head">
        {onBack || onClose ? (
          <button type="button" className="round" aria-label={onBack ? t('Back') : t('Close')} onClick={onBack ?? onClose}>
            <Icon d={onBack ? icons.back : icons.close} />
          </button>
        ) : (
          (lead ?? <span />)
        )}
        <div className="flow-title">{head}</div>
        <span className="flow-action">{action}</span>
      </div>
      <div className="flow-body">{children}</div>
      {foot && <div className="flow-foot">{foot}</div>}
      {pad}
    </>
  );
}

/** close, for a button in the flow, lets it leave first. */
export function Flow({ label, onClose, children }: { label: string; onClose: () => void; children: (close: () => void) => ReactNode }) {
  const ref = useRef<HTMLDialogElement>(null);
  const [closing, setClosing] = useState(false);
  useToastHost(ref);
  // Once it's gone, a late close (an undo's, say) must not close what's open since.
  const here = useRef(false);
  const close = useCallback(() => {
    if (closing || !here.current) return;
    if (still()) return onClose();
    setClosing(true);
    setTimeout(onClose, 180);
  }, [closing, onClose]);
  useEffect(() => {
    here.current = true;
    return () => {
      here.current = false;
    };
  }, []);
  useEffect(() => {
    const d = ref.current;
    if (d && !d.open) {
      d.showModal();
      // showModal focuses the first control; without a field that asks, the flow itself is read out instead.
      (d.querySelector<HTMLElement>('[data-autofocus]') ?? d).focus();
    }
    return () => d?.close();
  }, []);
  return (
    <dialog
      ref={ref}
      tabIndex={-1}
      className={closing ? 'flow closing' : 'flow'}
      aria-label={label}
      onCancel={(e) => {
        if (e.target !== ref.current) return; // a dialog opened over it
        e.preventDefault();
        close();
      }}
    >
      {children(close)}
    </dialog>
  );
}
