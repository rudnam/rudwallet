package wallet

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"slices"
	"strconv"
	"time"

	"github.com/rudnam/wallet-app/internal/db"
)

// BankPreview is what a bank's file would import: a PayPay preview's shape
// (the file is one way of paying, Methods[0], whose account the user
// picks), with the format the file was read by and what the set-up shows.
type BankPreview struct {
	PayPayPreview
	Format BankFormat `json:"format"`
	File   BankFile   `json:"file"`
	// Source is set when the file is one RudWallet has its own import for
	// ("paypay", "mufg", "paypaybank", "vpass", "budgetbakers"): import it there.
	Source string `json:"source,omitempty"`
}

// bankMethod names the file as a way of paying in a preview.
const bankMethod = "file"

// bankFile is a file read for importing: its rows, the format they are
// read by, and how it is known again.
type bankFile struct {
	table  [][]string
	format BankFormat
	sig    string
	saved  bool
}

// readBankFile reads a file and finds its format: format if given, else
// the one saved for files like it, else a guess.
func (s *Store) readBankFile(ctx context.Context, userID int64, data []byte, format *BankFormat) (bankFile, error) {
	text, err := decodeText(data)
	if err != nil {
		return bankFile{}, err
	}
	table, err := readTable(text)
	if err != nil {
		return bankFile{}, err
	}
	f := bankFile{table: table}
	if format != nil {
		if err := checkFormat(*format, table); err != nil {
			return f, err
		}
		f.format, f.sig = *format, signature(table, format.HeaderRow)
		return f, nil
	}
	header := findHeader(table)
	f.sig = signature(table, header)
	var raw []byte
	err = s.db.QueryRowContext(ctx, `SELECT format FROM import_formats WHERE user_id = $1 AND signature = $2`, userID, f.sig).Scan(&raw)
	switch {
	case err == nil:
		if json.Unmarshal(raw, &f.format) == nil && checkFormat(f.format, table) == nil {
			f.saved = true
			return f, nil
		}
	case !errors.Is(err, sql.ErrNoRows):
		return f, err
	}
	f.format = guessFormat(table, header)
	return f, nil
}

// builtIn names the import RudWallet has of its own for a file, if any:
// one its own reader takes without a problem.
func builtIn(data []byte, currency string) string {
	var res ImportResult
	if currency == "JPY" {
		if rows, err := readPayPay(data, &res); err == nil && len(rows) > 0 && len(res.Problems) == 0 {
			return SourcePayPay
		}
		if rows, err := readMUFG(data); err == nil && len(rows) > 0 {
			return SourceMUFG
		}
		if rows, err := readPayPayBank(data); err == nil && len(rows) > 0 {
			return SourcePayPayBank
		}
		res = ImportResult{}
		if rows, err := readVpass(data, &res); err == nil && len(rows) > 0 && len(res.Problems) == 0 {
			return SourceVpass
		}
	}
	res = ImportResult{}
	if rows, err := readBudgetBakers(data, currency, time.UTC, &res); err == nil && len(rows) > 0 && len(res.Problems) == 0 {
		return SourceBudgetBakers
	}
	return ""
}

// PreviewBank reads a bank's file by format (nil: the one saved for files
// like it, else a guess), and says what importing it with accounts and
// categories would do.
func (s *Store) PreviewBank(ctx context.Context, userID int64, data []byte, format *BankFormat, zone *time.Location, accounts map[string]AccountPick, categories []CategoryChoice) (BankPreview, error) {
	p := BankPreview{PayPayPreview: PayPayPreview{Methods: []PayPayMethod{}, Categories: []ImportCategory{}, Rows: []ImportRow{}, Problems: []string{}}}
	st, err := s.Settings(ctx, userID)
	if err != nil {
		return p, err
	}
	if format == nil {
		if p.Source = builtIn(data, st.Currency); p.Source != "" {
			return p, nil
		}
	}
	file, err := s.readBankFile(ctx, userID, data, format)
	if err != nil {
		return p, err
	}
	p.Format = file.format
	p.File = bankFileShown(file)
	res := ImportResult{Problems: []string{}}
	rows := readBank(file.table, file.format, file.sig, CurrencyExponent(st.Currency), zone, &res)
	p.Records, p.Problems = len(rows), res.Problems
	for _, r := range rows {
		if p.From == nil || r.when.Before(*p.From) {
			p.From = &r.when
		}
		if p.To == nil || r.when.After(*p.To) {
			p.To = &r.when
		}
	}
	method, err := s.bankAccount(ctx, userID, file.sig, len(rows))
	if err != nil {
		return p, err
	}
	p.Methods = []PayPayMethod{method}
	cats, err := s.Categories(ctx, userID)
	if err != nil {
		return p, err
	}
	rules, err := s.payeeRules(ctx, userID)
	if err != nil {
		return p, err
	}
	dry, err := s.importBank(ctx, userID, file, rows, accounts, categories, true)
	if err != nil {
		return p, err
	}
	p.New, p.Duplicates, p.Matched, p.Rows = dry.Imported, dry.Duplicates, dry.Matched, dry.Rows
	index := map[string]int{}
	for i, r := range rows {
		if !dry.added[i] || PayeeKey(r.payee) == "" {
			continue
		}
		k := groupKey(r.kind, r.payee)
		if _, ok := index[k]; !ok {
			g := ImportCategory{Name: r.payee, Kind: r.kind}
			if id := rules.match(r.payee); id != nil && kindOf(cats, *id) == r.kind {
				g.CategoryID, g.Learned = id, true
			} else if d := guessCategory(r.kind, r.payee, ""); d != "" {
				suggestNamed(cats, &g, d)
			}
			index[k] = len(p.Categories)
			p.Categories = append(p.Categories, g)
		}
		g := &p.Categories[index[k]]
		g.Count++
		g.Total += r.amount
	}
	sortGroups(p.Categories)
	slices.SortStableFunc(p.Categories, func(a, b ImportCategory) int {
		switch {
		case a.Learned == b.Learned:
			return 0
		case b.Learned:
			return -1
		}
		return 1
	})
	p.NewCategories = missingDefaults(cats)
	return p, nil
}

// bankFileShown is the file as the set-up shows it: the columns' names
// (or "1", "2"… without a header row) and its first rows.
func bankFileShown(f bankFile) BankFile {
	cols := 0
	for _, r := range f.table {
		cols = max(cols, len(r))
	}
	out := BankFile{Columns: make([]string, cols), Sample: [][]string{}, Saved: f.saved}
	for i := range out.Columns {
		if f.format.HeaderRow >= 0 {
			out.Columns[i] = cell(f.table[f.format.HeaderRow], i)
		}
		if out.Columns[i] == "" {
			out.Columns[i] = strconv.Itoa(i + 1)
		}
	}
	data := f.table[f.format.HeaderRow+1:]
	for i, r := range data {
		if i == 5 {
			break
		}
		row := make([]string, cols)
		for j := range row {
			row[j] = clip(cell(r, j), 40)
		}
		out.Sample = append(out.Sample, row)
	}
	if len(data) > 50 {
		data = data[:50]
	}
	out.DatesAmbiguous = datesAmbiguous(data, f.format.Date)
	if f.format.Amount >= 0 {
		out.OneSign = true
		for _, r := range data {
			if v, ok := parseMoney(cell(r, f.format.Amount), 2); ok && v < 0 {
				out.OneSign = false
				break
			}
		}
	}
	return out
}

// bankAccount is the file as a way of paying, with the account suggested
// for it: the one chosen for files like it last time, else a new one.
func (s *Store) bankAccount(ctx context.Context, userID int64, sig string, count int) (PayPayMethod, error) {
	m := PayPayMethod{Method: bankMethod, Count: count, NewName: "Bank", NewKind: "bank"}
	var id int64
	err := s.db.QueryRowContext(ctx,
		`SELECT r.account_id FROM source_rules r JOIN wallet_accounts a ON a.id = r.account_id AND a.user_id = r.user_id
		 WHERE r.user_id = $1 AND r.source = $2 AND NOT a.archived`, userID, bankRulePrefix+sig).Scan(&id)
	switch {
	case err == nil:
		m.AccountID = &id
	case !errors.Is(err, sql.ErrNoRows):
		return m, err
	}
	return m, nil
}

// ImportBank imports a bank's file by format (nil: the saved one, else the
// guess), into the account accounts["file"] picks, and keeps the format
// for files like it, and the account for the next one. Categories are as
// for a Vpass statement. Each row is recorded once: importing an
// overlapping file again adds only what is new, and a payment already
// recorded another way (by hand, or from a notification), the same amount
// within a day, is matched instead.
func (s *Store) ImportBank(ctx context.Context, userID int64, data []byte, format *BankFormat, zone *time.Location, accounts map[string]AccountPick, categories []CategoryChoice) (ImportResult, error) {
	st, err := s.Settings(ctx, userID)
	if err != nil {
		return ImportResult{}, err
	}
	file, err := s.readBankFile(ctx, userID, data, format)
	if err != nil {
		return ImportResult{}, err
	}
	res := ImportResult{Problems: []string{}}
	rows := readBank(file.table, file.format, file.sig, CurrencyExponent(st.Currency), zone, &res)
	if len(rows) == 0 {
		return res, invalid("No records were found in the file. Check the date's and the amount's columns.")
	}
	out, err := s.importBank(ctx, userID, file, rows, accounts, categories, false)
	out.Problems = append(res.Problems, out.Problems...)
	return out, err
}

func (s *Store) importBank(ctx context.Context, userID int64, file bankFile, rows []bankRow, accounts map[string]AccountPick, categories []CategoryChoice, dry bool) (ImportResult, error) {
	res := ImportResult{Problems: []string{}}
	method, err := s.bankAccount(ctx, userID, file.sig, len(rows))
	if err != nil {
		return res, err
	}
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return res, err
	}
	defer tx.Rollback()

	pick := accounts[bankMethod]
	account := pick.ID
	if account != 0 {
		var ok bool
		if err := tx.QueryRowContext(ctx, `SELECT true FROM wallet_accounts WHERE user_id = $1 AND id = $2`, userID, account).Scan(&ok); errors.Is(err, sql.ErrNoRows) {
			return res, db.ErrNotFound
		} else if err != nil {
			return res, err
		}
	}
	name := pick.NewName
	if account == 0 && name == "" && method.AccountID != nil {
		account = *method.AccountID
	}
	if account == 0 {
		if name == "" {
			name = method.NewName
		}
		var made bool
		if account, made, err = accountNamed(ctx, tx, userID, name, method.NewKind); err != nil {
			return res, err
		}
		if made {
			res.AccountsCreated++
		}
	}
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO source_rules (user_id, source, account_id) VALUES ($1, $2, $3)
		 ON CONFLICT (user_id, source) DO UPDATE SET account_id = EXCLUDED.account_id`,
		userID, bankRulePrefix+file.sig, account); err != nil {
		return res, err
	}
	raw, err := json.Marshal(file.format)
	if err != nil {
		return res, err
	}
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO import_formats (user_id, signature, format) VALUES ($1, $2, $3)
		 ON CONFLICT (user_id, signature) DO UPDATE SET format = EXCLUDED.format, updated_at = $4`,
		userID, file.sig, string(raw), db.Now()); err != nil {
		return res, err
	}

	ic, err := newImportCategories(ctx, tx, s, userID)
	if err != nil {
		return res, err
	}
	chosen := map[string]CategoryChoice{}
	for _, ch := range categories {
		chosen[groupKey(ch.Kind, ch.Name)] = ch
	}
	resolved := map[string]*int64{}
	learned := map[string]bool{}
	category := func(r bankRow) (*int64, error) {
		k := groupKey(r.kind, r.payee)
		ch, ok := chosen[k]
		if !ok {
			if r.kind != "expense" {
				return nil, nil
			}
			return s.ruleCategory(ctx, userID, r.payee)
		}
		id, done := resolved[k]
		if !done {
			ch.Kind = r.kind
			var err error
			if id, err = ic.choose(ch); err != nil {
				return nil, err
			}
			resolved[k] = id
		}
		if key := PayeeKey(r.payee); id != nil && r.kind == "expense" && key != "" && !learned[key] {
			learned[key] = true
			if _, err := tx.ExecContext(ctx,
				`INSERT INTO payee_rules (user_id, payee_key, category_id) VALUES ($1, $2, $3)
				 ON CONFLICT (user_id, payee_key) DO UPDATE SET category_id = EXCLUDED.category_id`,
				userID, key, *id); err != nil {
				return nil, err
			}
		}
		return id, nil
	}

	keys := make([]string, len(rows))
	for i, r := range rows {
		keys[i] = r.key
	}
	run, err := newImportRun(ctx, tx, userID, SourceBank, bankKeyPrefix, keys, dry)
	if err != nil {
		return res, err
	}
	names, err := accountNames(ctx, tx, userID)
	if err != nil {
		return res, err
	}
	res.Rows, res.added = []ImportRow{}, map[int]bool{}
	for i, r := range rows {
		t := Transaction{Kind: r.kind, Amount: r.amount, AccountID: account, OccurredAt: r.when, Payee: r.payee}
		row := ImportRow{OccurredAt: r.when, Kind: r.kind, Amount: r.amount, Payee: r.payee, Account: names[account], AllDay: r.allDay}
		run.period(r.when)
		// A day's row may be the payment recorded at its moment: a day either side of noon covers the day.
		window := 24 * time.Hour
		if !r.allDay {
			window = SameMoment
		}
		status, id, err := run.check(r.key, t, window)
		if err != nil {
			return res, err
		}
		if status == "" {
			if t.CategoryID, err = category(r); err != nil {
				return res, err
			}
			if id, err = run.add(t, r.key); err != nil {
				return res, err
			}
			status = "new"
			res.Imported++
			res.added[i] = true
		} else {
			row.MatchedID = &id
			if status == "imported" {
				res.Duplicates++
			} else {
				res.Matched++
			}
		}
		row.Status = status
		res.Rows = append(res.Rows, row)
	}
	res.CategoriesCreated = ic.created
	if err := run.finish(&res, 0, 0); err != nil {
		return res, err
	}
	if dry {
		return res, nil
	}
	return res, tx.Commit()
}
