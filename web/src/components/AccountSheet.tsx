// Which account, and which of an investment account's funds: sheets the forms open.
import { useState } from 'react';
import type { Account, Fund } from '../api';
import { t } from '../i18n';
import { useWallet } from '../wallet';
import { AccountMark } from './AccountMark';
import { Dialog } from './Dialog';
import { AddFund } from './Funds';
import { Icon, icons } from './Icon';

export function AccountSheet({ title, accounts, chosen, onPick, onClose }: { title: string; accounts: Account[]; chosen: number; onPick: (id: number) => void; onClose: () => void }) {
  const w = useWallet();
  return (
    <Dialog title={title} onClose={onClose}>
      <ul className="list flush account-rows">
        {accounts.map((a) => (
          <li key={a.id}>
            <button
              type="button"
              className="record"
              aria-pressed={a.id === chosen}
              onClick={() => {
                onPick(a.id);
                onClose();
              }}
            >
              <AccountMark account={a} />
              <span className="grow account-name">{a.name}</span>
              <span className="muted">{w.money(a.balance)}</span>
              {a.id === chosen && <Icon d={icons.check} className="picker-tick" />}
            </button>
          </li>
        ))}
      </ul>
    </Dialog>
  );
}

export function FundSheet({
  accountId,
  funds,
  chosen,
  onPick,
  onAdded,
  onClose,
}: {
  accountId: number;
  funds: Fund[];
  chosen: number | null;
  onPick: (id: number | null) => void;
  /** One was added here; it's picked too. */
  onAdded: (f: Fund) => void;
  onClose: () => void;
}) {
  const [adding, setAdding] = useState(false);
  if (adding) {
    return (
      <AddFund
        accountId={accountId}
        onClose={onClose}
        onAdded={(f) => {
          onAdded(f);
          onPick(f.id);
        }}
      />
    );
  }
  return (
    <Dialog title={t('Fund')} onClose={onClose}>
      <ul className="list flush">
        {[...funds.map((f) => ({ id: f.id as number | null, name: f.name })), { id: null, name: t('No fund') }].map((f) => (
          <li key={f.id}>
            <button
              type="button"
              className="record"
              aria-pressed={chosen === f.id}
              onClick={() => {
                onPick(f.id);
                onClose();
              }}
            >
              <span className="grow">{f.name}</span>
              {chosen === f.id && <Icon d={icons.check} className="picker-tick" />}
            </button>
          </li>
        ))}
        <li>
          <button type="button" className="record" onClick={() => setAdding(true)}>
            {t('Add fund')}
          </button>
        </li>
      </ul>
    </Dialog>
  );
}
