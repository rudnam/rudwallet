// Settings › Home screen widgets: what the Android app's widgets show, and
// how to add one. They use the app's own sign-in, so there's nothing to set up.
import { t, tx, type Key } from '../../i18n';

const widgets: Key[] = ['This month', 'Budgets', 'New record'];

export function WidgetSettings() {
  return (
    <>
      <p className="muted lede">
        {tx('Touch and hold an empty part of the home screen, tap {widgets}, and find {wallet}:', {
          widgets: <strong>{t('Widgets')}</strong>,
          wallet: <strong>Wallet</strong>,
        })}
      </p>
      <ul className="list card flush" aria-label={t('Widgets')}>
        {widgets.map((w) => (
          <li key={w} className="record">
            <span className="record-title">{t(w)}</span>
          </li>
        ))}
      </ul>
    </>
  );
}
