// AI assistants: access tokens that let any MCP client (the Claude app,
// Claude Desktop, Claude Code, ChatGPT, Cursor, …) connect to the wallet, to
// sort records and answer questions about spending.
import { useEffect, useState, type FormEvent } from 'react';
import { api, errorMessage, type MCPToken } from '../../api';
import { Icon, icons } from '../../components/Icon';
import { formatDay } from '../../money';
import { useWallet } from '../../wallet';
import { t, t as tr } from '../../i18n';
import { rows } from '../../motion';

export function ClaudeSettings() {
  const { me } = useWallet();
  if (me.demo) {
    // A demo can't make tokens: it would reach outside the app.
    return (
      <div className="card stack">
        <p>{t('Connecting an AI assistant needs an account of your own; it isn’t available in the demo.')}</p>
      </div>
    );
  }
  return <Connections />;
}

/** Where MCP clients connect: this site. */
const mcpURL = `${location.origin}/mcp`;

/** What the user pastes to set up tracking; the steps are in the server's own guide (internal/mcp/email.go), so they can change. */
const emailPrompt = () => t('Set up email tracking in Save. Read Save’s email tracking guide and follow it.');

function Connections() {
  const [tokens, setTokens] = useState<MCPToken[] | null>(() => api.seen.mcpTokens() ?? null);
  const [name, setName] = useState('');
  const [fresh, setFresh] = useState<MCPToken | null>(null);
  const [copied, setCopied] = useState('');
  const [error, setError] = useState('');

  useEffect(() => {
    api.mcpTokens().then(setTokens, (err) => setError(errorMessage(err)));
  }, []);

  async function create(e: FormEvent) {
    e.preventDefault();
    setError('');
    try {
      const t = await api.createMCPToken(name.trim() || 'AI assistant');
      setFresh(t);
      setName('');
      setTokens(await api.mcpTokens());
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  async function remove(t: MCPToken) {
    if (!confirm(tr('Disconnect "{name}"? It can no longer reach your wallet.', { name: t.name }))) return;
    try {
      await api.deleteMCPToken(t.id);
      if (fresh?.id === t.id) setFresh(null);
      setTokens(await api.mcpTokens());
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  async function copy(text: string, what: string) {
    try {
      await navigator.clipboard.writeText(text);
      setCopied(what);
      setTimeout(() => setCopied(''), 2000);
    } catch {
      setCopied('');
    }
  }

  const token = fresh?.token ?? '<your token>';
  const claudeCode = `claude mcp add --transport http wallet ${mcpURL} --header "Authorization: Bearer ${token}"`;
  const desktop = JSON.stringify(
    {
      mcpServers: {
        wallet: {
          command: 'npx',
          args: ['-y', 'mcp-remote', mcpURL, '--header', 'Authorization:${WALLET_TOKEN}'],
          env: { WALLET_TOKEN: `Bearer ${token}` },
        },
      },
    },
    null,
    2,
  );

  return (
    <div className="stack assistants">
      <ul className="list card flush">
        <li>
          <button type="button" className="record copy-row" onClick={() => copy(mcpURL, 'address')}>
            <span className="grow">
              <span className="muted small">{t('Address')}</span>
              <span className="ellipsis" data-testid="mcp-url">
                {mcpURL}
              </span>
            </span>
            <Icon d={copied === 'address' ? icons.check : icons.copy} className="nav-icon" />
          </button>
        </li>
        <li>
          <a className="record" href="https://claude.ai/customize/connectors" target="_blank" rel="noreferrer" onClick={() => void copy(mcpURL, 'address')}>
            <span className="grow record-title">{t('Copy and open Claude')}</span>
            <Icon d={icons.chevron} className="nav-icon muted" />
          </a>
        </li>
      </ul>

      {tokens && tokens.length > 0 && (
        <section>
          <div className="section-head">
            <h2>{t('Connections')}</h2>
          </div>
          <ul ref={rows} className="list card flush" aria-label={t('Connections')}>
            {tokens.map((t) => (
              <li key={t.id} className="record">
                <span className="grow">
                  <span className="record-title">{t.name}</span>
                  <span className="muted small">
                    {t.last_used_at ? tr('Last used {day}', { day: formatDay(new Date(t.last_used_at)) }) : tr('Not used yet')}
                    {t.read_only && tr(', read-only')}
                  </span>
                </span>
                <button type="button" className="link danger" onClick={() => remove(t)}>
                  {tr('Disconnect')}
                </button>
              </li>
            ))}
          </ul>
        </section>
      )}

      <section>
        <div className="section-head">
          <h2>{t('Track from email')}</h2>
        </div>
        <button type="button" className="card copy-row" aria-label={t('Copy prompt')} onClick={() => copy(emailPrompt(), 'email')}>
          <span className="grow">{emailPrompt()}</span>
          <Icon d={copied === 'email' ? icons.check : icons.copy} className="nav-icon" />
        </button>
      </section>

      <details className="card token-setup">
        <summary>{t('Connect with a token')}</summary>
        <div className="stack">
          <form className="row wrap" onSubmit={create}>
            <label className="field grow">
              {t('Name')}
              <input maxLength={60} placeholder="Claude Desktop" value={name} onChange={(e) => setName(e.target.value)} />
            </label>
            <button type="submit" className="align-end">
              {t('Make a token')}
            </button>
          </form>
          {fresh?.token && (
            <div className="stack tight" role="status">
              <strong>{t("Copy this token now. It won't be shown again.")}</strong>
              <button type="button" className="code-button" onClick={() => copy(fresh.token!, 'token')}>
                <code data-testid="mcp-token">{fresh.token}</code> <Icon d={copied === 'token' ? icons.check : icons.copy} className="inline-icon" />
              </button>
            </div>
          )}
          <div className="stack tight">
            <h3>Claude Code</h3>
            <button type="button" className="code-button" onClick={() => copy(claudeCode, 'code')}>
              <code>{claudeCode}</code> <Icon d={copied === 'code' ? icons.check : icons.copy} className="inline-icon" />
            </button>
          </div>
          <div className="stack tight">
            <h3>claude_desktop_config.json</h3>
            <button type="button" className="code-button" onClick={() => copy(desktop, 'desktop')}>
              <pre className="small">{desktop}</pre>
              <Icon d={copied === 'desktop' ? icons.check : icons.copy} className="inline-icon" />
            </button>
          </div>
        </div>
      </details>
      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
    </div>
  );
}
