// The top of a page opened from another: the way back, its name, and at most one action.
import type { ReactNode } from 'react';
import { Icon, icons } from './Icon';

export function SubHead({ back, from, title, children }: { back: string; /** Where back leads, for a screen reader. */ from: string; title: string; children?: ReactNode }) {
  return (
    <header className="sub-head">
      <a className="round" href={back} aria-label={from}>
        <Icon d={icons.back} />
      </a>
      <h1 className="ellipsis">{title}</h1>
      <span className="sub-head-action">{children}</span>
    </header>
  );
}
