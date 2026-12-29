// A change of category for one payment, or for its whole shop.
import { t } from '../i18n';
import { Dialog } from './Dialog';

export function OneOrAll({ question, payee, onAnswer, onClose }: { question: string; payee: string; onAnswer: (all: boolean) => void; onClose: () => void }) {
  const answer = (all: boolean) => {
    onAnswer(all);
    onClose();
  };
  return (
    <Dialog title={question} className="one-or-all" onClose={onClose}>
      <button type="button" className="cta" data-autofocus onClick={() => answer(true)}>
        <span className="ellipsis">{t('All from {shop}', { shop: payee })}</span>
      </button>
      <button type="button" className="cta-quiet" onClick={() => answer(false)}>
        {t('Only this one')}
      </button>
    </Dialog>
  );
}
