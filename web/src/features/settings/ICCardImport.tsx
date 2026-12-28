// Settings › Import › IC card: transit IC cards (Suica, PASMO, ICOCA…) are
// read over NFC by the Android app, which imports them itself; here it says so.
import { t } from '../../i18n';

export function ICCardImport() {
  return (
    <div className="card stack">
      <h2>{t('IC card')}</h2>
      <p className="muted">{t('This works in the Android app, on a phone with NFC.')}</p>
    </div>
  );
}
