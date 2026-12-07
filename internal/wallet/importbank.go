package wallet

import (
	"bytes"
	"crypto/sha256"
	"encoding/csv"
	"encoding/hex"
	"errors"
	"io"
	"regexp"
	"strconv"
	"strings"
	"time"
	"unicode"
	"unicode/utf16"
	"unicode/utf8"

	"golang.org/x/text/encoding/japanese"
	"golang.org/x/text/width"
)

// Any bank's or card's statement file (CSV, or the like with ; or tabs):
// the user says once which column is the date, the amount (or money out
// and money in), and what it was, and the file's layout is kept as theirs
// (BankFormat), known again by its header row the next time. What the
// columns are is guessed first, from their names in many languages and
// from what they hold, so most files need only a look and "Next".

// BankFormat is which column of a file holds what. Columns count from 0; -1
// is none.
type BankFormat struct {
	// HeaderRow is the row naming the columns (0 is the first), or -1 if
	// the file has none: the rows after it are the records.
	HeaderRow int `json:"header_row"`
	Date      int `json:"date"`
	// DateOrder is how a date writes its day, month and year where the
	// year doesn't come first: "dmy" (31/12/2026) or "mdy" (12/31/2026).
	// A date with its year first is always year, month, day.
	DateOrder string `json:"date_order"`
	// Amount is one column of amounts, money out less than zero unless
	// OutPositive; or Out and In are two columns, money out and money in.
	Amount      int  `json:"amount"`
	Out         int  `json:"out"`
	In          int  `json:"in"`
	OutPositive bool `json:"out_positive"`
	// Description says what it was: the shop, who paid, the bank's words.
	Description int `json:"description"`
}

// BankFile is a file as the set-up shows it: its columns' names and its
// first rows, with what the reading can't tell by itself.
type BankFile struct {
	Columns []string   `json:"columns"`
	Sample  [][]string `json:"sample"`
	// Saved: the format is the one the user set up for files like this.
	Saved bool `json:"saved"`
	// DatesAmbiguous: every date could be day-first or month-first
	// (03/04/2026), so the user is asked which.
	DatesAmbiguous bool `json:"dates_ambiguous"`
	// OneSign: the amount column has no amount below zero, so whether
	// they are money out or in is the user's to say.
	OneSign bool `json:"one_sign"`
}

// bankRow is one record of the file.
type bankRow struct {
	line   int
	when   time.Time
	allDay bool
	kind   string // expense or income
	amount int64
	payee  string
	key    string
}

// bankKeyPrefix starts the import_key of each row imported from a bank's file.
const bankKeyPrefix = "bk:"

// bankRulePrefix marks the account remembered for a format in source_rules.
const bankRulePrefix = "bank-csv:"

// decodeText is a file's text: UTF-8 (a byte-order mark dropped), UTF-16
// with its mark (as Excel saves "Unicode text"), else Shift_JIS, as
// Japanese banks write.
func decodeText(data []byte) (string, error) {
	switch {
	case bytes.HasPrefix(data, []byte("\xEF\xBB\xBF")):
		data = data[3:]
	case bytes.HasPrefix(data, []byte("\xFF\xFE")), bytes.HasPrefix(data, []byte("\xFE\xFF")):
		big := data[0] == 0xFE
		data = data[2:]
		u := make([]uint16, len(data)/2)
		for i := range u {
			if big {
				u[i] = uint16(data[2*i])<<8 | uint16(data[2*i+1])
			} else {
				u[i] = uint16(data[2*i+1])<<8 | uint16(data[2*i])
			}
		}
		return string(utf16.Decode(u)), nil
	}
	if utf8.Valid(data) {
		return string(data), nil
	}
	out, err := japanese.ShiftJIS.NewDecoder().Bytes(data)
	if err != nil {
		return "", invalid("the file isn't text")
	}
	return string(out), nil
}

// readTable reads the rows of a file separated by commas, semicolons or
// tabs: whichever splits its first lines most evenly into the most columns.
func readTable(text string) ([][]string, error) {
	lines := strings.SplitN(text, "\n", 21)
	if len(lines) > 20 {
		lines = lines[:20]
	}
	best, bestScore := ',', -1
	for _, sep := range []rune{',', ';', '\t', '|'} {
		r := csv.NewReader(strings.NewReader(strings.Join(lines, "\n")))
		r.Comma, r.FieldsPerRecord, r.LazyQuotes = sep, -1, true
		counts := map[int]int{}
		for {
			rec, err := r.Read()
			if err != nil {
				break
			}
			if len(rec) > 1 {
				counts[len(rec)]++
			}
		}
		// The most rows with the same number of columns, more columns winning a tie.
		for n, c := range counts {
			if score := c*100 + n; score > bestScore {
				best, bestScore = sep, score
			}
		}
	}
	r := csv.NewReader(strings.NewReader(text))
	r.Comma, r.FieldsPerRecord, r.LazyQuotes = best, -1, true
	var rows [][]string
	for {
		rec, err := r.Read()
		if errors.Is(err, io.EOF) {
			break
		}
		if err != nil {
			return nil, invalid("line %d can't be read", len(rows)+1)
		}
		for i := range rec {
			rec[i] = strings.TrimSpace(rec[i])
		}
		if strings.Join(rec, "") == "" {
			continue
		}
		rows = append(rows, rec)
	}
	if len(rows) == 0 {
		return nil, invalid("the file is empty")
	}
	return rows, nil
}

func cell(row []string, i int) string {
	if i < 0 || i >= len(row) {
		return ""
	}
	return row[i]
}

// findHeader is the row naming the columns: the last of the first rows
// that has no date and no amount but names two columns or more, before the
// first row with a date. -1 if the records start at once.
func findHeader(rows [][]string) int {
	header := -1
	for i, row := range rows {
		if i >= 15 {
			break
		}
		dated := false
		for _, c := range row {
			if _, ok := anyDate(c); ok {
				dated = true
				break
			}
		}
		if dated {
			break
		}
		named := 0
		for _, c := range row {
			if c != "" && !numberish(c) {
				named++
			}
		}
		if named >= 2 {
			header = i
		}
	}
	return header
}

// numberish: the cell is a number, an amount or a date, not a name.
func numberish(s string) bool {
	if _, ok := parseMoney(s, 2); ok {
		return true
	}
	_, ok := anyDate(s)
	return ok
}

// Column names, in the languages most banks write in.
var (
	dateNames   = regexp.MustCompile(`(?i)date|datum|fecha|data|tanggal|ngày|วันที่|日付|日時|利用日|取引日|年月日|일자|날짜|日期|交易时间|transaction time|posted|valuta|buchungstag|wertstellung`)
	amountNames = regexp.MustCompile(`(?i)amount|betrag|importe|monto|valor|montant|bedrag|kwota|tutar|jumlah|nominal|số tiền|จำนวนเงิน|金額|利用金額|금액|金额|sum|value`)
	outNames    = regexp.MustCompile(`(?i)debit|withdraw|money out|paid out|out\b|outflow|expense|spent|cargo|débito|saída|retrait|ausgang|soll|uscit|afschrijving|wypłat|keluar|chi|ถอน|お支払|出金|支出|引出|출금|支出|支出金额`)
	inNames     = regexp.MustCompile(`(?i)credit|deposit|money in|paid in|\bin\b|inflow|income|received|abono|crédito|entrada|dépôt|eingang|haben|entrat|bijschrijving|wpłat|masuk|thu|ฝาก|お預入|預入|入金|收入|입금|收入金额`)
	// What it was: the strongest names first, then the weaker ones (a "Details"
	// column is often DEBIT or CREDIT).
	descWeak     = regexp.MustCompile(`(?i)details?|memo|reference|particular|name`)
	descNames    = regexp.MustCompile(`(?i)desc|narrat|payee|merchant|shop|store|counterpart|concepto|descrip|libellé|verwendungszweck|empfänger|beschrijving|opis|açıklama|keterangan|uraian|nội dung|รายละเอียด|摘要|内容|利用店|お店|店名|取引先|적요|내용|摘要|交易对方|商品`)
	balanceNames = regexp.MustCompile(`(?i)balance|saldo|solde|kontostand|bakiye|số dư|ยอดคงเหลือ|残高|잔액|余额`)
)

// guessFormat guesses which column holds what, from the columns' names
// and, where they don't say, from what they hold.
func guessFormat(rows [][]string, header int) BankFormat {
	f := BankFormat{HeaderRow: header, Date: -1, Amount: -1, Out: -1, In: -1, Description: -1, DateOrder: "dmy"}
	cols := 0
	for _, r := range rows {
		cols = max(cols, len(r))
	}
	names := make([]string, cols)
	if header >= 0 {
		copy(names, rows[header])
	}
	data := rows[header+1:]
	if len(data) > 50 {
		data = data[:50]
	}
	// share of the rows whose cell in column i passes ok.
	share := func(i int, ok func(string) bool) float64 {
		n, yes := 0, 0
		for _, r := range data {
			if c := cell(r, i); c != "" {
				n++
				if ok(c) {
					yes++
				}
			}
		}
		if n == 0 {
			return 0
		}
		return float64(yes) / float64(n)
	}
	isDate := func(s string) bool { _, ok := anyDate(s); return ok }
	isMoney := func(s string) bool { _, ok := parseMoney(s, 2); return ok }
	taken := map[int]bool{}
	// By name first, then by what the column holds.
	byName := func(re *regexp.Regexp, ok func(string) bool) int {
		for i, n := range names {
			if !taken[i] && n != "" && re.MatchString(n) && !balanceNames.MatchString(n) && (ok == nil || share(i, ok) >= 0.6) {
				return i
			}
		}
		return -1
	}
	if f.Date = byName(dateNames, isDate); f.Date < 0 {
		for i := 0; i < cols; i++ {
			if share(i, isDate) >= 0.8 {
				f.Date = i
				break
			}
		}
	}
	taken[f.Date] = true
	out, in := byName(outNames, isMoneyOrBlank), byName(inNames, isMoneyOrBlank)
	if out >= 0 && in >= 0 && out != in {
		f.Out, f.In = out, in
		taken[out], taken[in] = true, true
	} else {
		if f.Amount = byName(amountNames, isMoney); f.Amount < 0 {
			// The first column of amounts that isn't a balance.
			for i := 0; i < cols; i++ {
				if !taken[i] && !balanceNames.MatchString(names[i]) && share(i, isMoney) >= 0.8 {
					f.Amount = i
					break
				}
			}
		}
		taken[f.Amount] = true
	}
	if f.Description = byName(descNames, nil); f.Description < 0 {
		f.Description = byName(descWeak, nil)
	}
	if f.Description < 0 {
		// The column with the longest text that isn't a number.
		bestLen := 0
		for i := 0; i < cols; i++ {
			if taken[i] || share(i, numberish) > 0.5 {
				continue
			}
			l := 0
			for _, r := range data {
				l += utf8.RuneCountInString(cell(r, i))
			}
			if l > bestLen {
				f.Description, bestLen = i, l
			}
		}
	}
	f.DateOrder = dateOrder(data, f.Date)
	if f.Amount >= 0 && share(f.Amount, func(s string) bool { v, ok := parseMoney(s, 2); return ok && v < 0 }) == 0 {
		// No amount below zero: a card's statement lists what was spent.
		f.OutPositive = true
	}
	return f
}

func isMoneyOrBlank(s string) bool { _, ok := parseMoney(s, 2); return ok || s == "" || s == "-" }

// dateOrder is "mdy" if a date in the column can only be month first
// (12/31/2026), else "dmy".
func dateOrder(rows [][]string, col int) string {
	for _, r := range rows {
		if m := slashDate.FindStringSubmatch(cell(r, col)); m != nil {
			if b, _ := strconv.Atoi(m[2]); b > 12 {
				return "mdy"
			}
		}
	}
	return "dmy"
}

// datesAmbiguous: no date in the column says whether day or month comes first.
func datesAmbiguous(rows [][]string, col int) bool {
	seen := false
	for _, r := range rows {
		if m := slashDate.FindStringSubmatch(cell(r, col)); m != nil {
			a, _ := strconv.Atoi(m[1])
			b, _ := strconv.Atoi(m[2])
			if a > 12 || b > 12 {
				return false
			}
			if a != b {
				seen = true
			}
		}
	}
	return seen
}

var (
	// 2026-12-31, 2026/12/31, 2026.12.31, 20261231, with a time perhaps.
	isoDate = regexp.MustCompile(`^(\d{4})[-/.]?(\d{1,2})[-/.]?(\d{1,2})(?:[T ]+(\d{1,2}):(\d{2})(?::(\d{2}))?)?\s*$`)
	// 31/12/2026 or 12/31/2026 (or 31.12.26), with a time perhaps.
	slashDate = regexp.MustCompile(`^(\d{1,2})[-/.](\d{1,2})[-/.](\d{2}|\d{4})(?:[T ,]+(\d{1,2}):(\d{2})(?::(\d{2}))?\s*([AaPp][Mm])?)?\s*$`)
	// 2026年12月31日
	kanjiDate = regexp.MustCompile(`^(\d{4})年(\d{1,2})月(\d{1,2})日(?:\s*\(.\))?(?:\s*(\d{1,2}):(\d{2}))?\s*$`)
	// 31 Dec 2026, Dec 31, 2026, 31-Dec-26
	wordDate = regexp.MustCompile(`(?i)^(?:(\d{1,2})[\s-]+([a-z]{3,9})\.?[\s-]+(\d{2,4})|([a-z]{3,9})\.?\s+(\d{1,2}),?\s+(\d{4}))\s*$`)
)

var months = map[string]time.Month{"jan": 1, "feb": 2, "mar": 3, "apr": 4, "may": 5, "jun": 6, "jul": 7, "aug": 8, "sep": 9, "oct": 10, "nov": 11, "dec": 12,
	"ene": 1, "abr": 4, "ago": 8, "dic": 12, "fev": 2, "mai": 5, "set": 9, "out": 10, "dez": 12, "mär": 3, "okt": 10, "janv": 1, "févr": 2, "avr": 4, "juil": 7, "août": 8, "déc": 12}

// bankDate is a date (and time, if given) as order reads it.
type bankDate struct {
	y, m, d    int
	hh, mm, ss int
	timed      bool
}

// anyDate reads s as a date either way round.
func anyDate(s string) (bankDate, bool) {
	if d, ok := parseBankDate(s, "dmy"); ok {
		return d, true
	}
	return parseBankDate(s, "mdy")
}

func parseBankDate(s, order string) (bankDate, bool) {
	s = strings.TrimSpace(width.Fold.String(s))
	n := func(x string) int { v, _ := strconv.Atoi(x); return v }
	var d bankDate
	ok := false
	clock := func(h, m, sec, ampm string) {
		if h == "" {
			return
		}
		d.hh, d.mm, d.ss, d.timed = n(h), n(m), n(sec), true
		switch strings.ToLower(ampm) {
		case "pm":
			if d.hh < 12 {
				d.hh += 12
			}
		case "am":
			if d.hh == 12 {
				d.hh = 0
			}
		}
	}
	if m := isoDate.FindStringSubmatch(s); m != nil && (len(m[0]) >= 8) {
		d.y, d.m, d.d, ok = n(m[1]), n(m[2]), n(m[3]), true
		clock(m[4], m[5], m[6], "")
	} else if m := kanjiDate.FindStringSubmatch(s); m != nil {
		d.y, d.m, d.d, ok = n(m[1]), n(m[2]), n(m[3]), true
		clock(m[4], m[5], "", "")
	} else if m := slashDate.FindStringSubmatch(s); m != nil {
		a, b := n(m[1]), n(m[2])
		if order == "mdy" {
			a, b = b, a
		}
		d.d, d.m, d.y, ok = a, b, n(m[3]), true
		clock(m[4], m[5], m[6], m[7])
	} else if m := wordDate.FindStringSubmatch(s); m != nil {
		word, day, year := m[2], m[1], m[3]
		if m[4] != "" {
			word, day, year = m[4], m[5], m[6]
		}
		w := strings.ToLower(word)
		mon, found := months[w]
		if !found && len(w) >= 3 {
			mon, found = months[w[:3]]
		}
		if !found {
			return d, false
		}
		d.d, d.m, d.y, ok = n(day), int(mon), n(year), true
	}
	if !ok {
		return d, false
	}
	if d.y < 100 {
		d.y += 2000
	}
	if d.m < 1 || d.m > 12 || d.d < 1 || d.d > 31 || d.y < 1970 || d.y > 2100 || d.hh > 23 || d.mm > 59 {
		return d, false
	}
	return d, true
}

func (d bankDate) in(zone *time.Location) (time.Time, bool) {
	t := time.Date(d.y, time.Month(d.m), d.d, d.hh, d.mm, d.ss, 0, zone)
	if t.Day() != d.d { // 31 February
		return t, false
	}
	if !d.timed {
		t = t.Add(12 * time.Hour) // the day, at noon
	}
	return t, true
}

var moneyJunk = regexp.MustCompile(`[^\d,.'\-−()]`)

// parseMoney reads an amount as banks write it, in minor units of a
// currency with that many decimals: "-1,234.56", "1.234,56", "1 234,56",
// "(12.50)" or "12.50-" (less than zero), "€12,50", "12.50 CR" (money in)
// and "12.50 DR" (money out, as written without a sign).
func parseMoney(s string, exponent int) (int64, bool) {
	s = strings.TrimSpace(width.Fold.String(s))
	if s == "" || s == "-" {
		return 0, false
	}
	upper := strings.ToUpper(s)
	neg := strings.HasPrefix(s, "-") || strings.HasPrefix(s, "−") || strings.HasSuffix(s, "-") ||
		(strings.HasPrefix(s, "(") && strings.HasSuffix(s, ")")) || strings.HasSuffix(upper, "DR") || strings.HasSuffix(upper, " D")
	letters := 0
	for _, r := range s {
		if unicode.IsLetter(r) {
			letters++
		}
	}
	if letters > 4 { // words, not an amount with a currency
		return 0, false
	}
	s = moneyJunk.ReplaceAllString(s, "")
	s = strings.Trim(s, "-−()")
	if s == "" || strings.ContainsAny(s, "-−()") {
		return 0, false
	}
	s = strings.ReplaceAll(s, "'", "")
	whole, frac := s, ""
	if i := strings.LastIndexAny(s, ",."); i >= 0 {
		after := s[i+1:]
		// The last comma or point is decimal unless three digits follow it
		// and the same mark came before (1,234,567), or the currency has no decimals.
		decimal := len(after) != 3 || (exponent > 0 && strings.Count(s, string(s[i])) == 1 && strings.ContainsAny(s[:i], ",.") && !strings.Contains(s[:i], string(s[i])))
		if len(after) == 3 && strings.Count(s, string(s[i])) == 1 && !strings.ContainsAny(s[:i], ",.") {
			// "1,234" or "1.234": thousands, unless the currency has three decimals.
			decimal = exponent == 3
		}
		if decimal {
			whole, frac = s[:i], after
			if strings.ContainsRune(whole, rune(s[i])) {
				return 0, false // two decimal marks
			}
		}
	}
	whole = strings.NewReplacer(",", "", ".", "").Replace(whole)
	if whole == "" {
		whole = "0"
	}
	if strings.ContainsAny(frac, ",.") || len(frac) > exponent && strings.Trim(frac[min(exponent, len(frac)):], "0") != "" {
		return 0, false
	}
	if len(frac) > exponent {
		frac = frac[:exponent]
	}
	frac += strings.Repeat("0", exponent-len(frac))
	v, err := strconv.ParseInt(whole+frac, 10, 64)
	if err != nil {
		return 0, false
	}
	if neg {
		v = -v
	}
	return v, true
}

// signature is how a file's layout is known again: its header row's
// names, or, without one, how many columns it has.
func signature(rows [][]string, header int) string {
	var s string
	if header >= 0 {
		var names []string
		for _, n := range rows[header] {
			names = append(names, strings.ToLower(strings.Join(strings.Fields(width.Fold.String(n)), " ")))
		}
		s = "h:" + strings.Join(names, "\x1f")
	} else {
		w := 0
		for _, r := range rows {
			w = max(w, len(r))
		}
		s = "n:" + strconv.Itoa(w)
	}
	sum := sha256.Sum256([]byte(s))
	return hex.EncodeToString(sum[:12])
}

// checkFormat says what is wrong with a format for a file, in the user's words.
func checkFormat(f BankFormat, rows [][]string) error {
	w := 0
	for _, r := range rows {
		w = max(w, len(r))
	}
	in := func(i int) bool { return i >= 0 && i < w }
	switch {
	case f.HeaderRow < -1 || f.HeaderRow >= len(rows)-1:
		return invalid("Which row names the columns?")
	case !in(f.Date):
		return invalid("Choose the date's column.")
	case f.Amount >= 0 && !in(f.Amount), f.Amount < 0 && (!in(f.Out) || !in(f.In) || f.Out == f.In):
		return invalid("Choose the amount's column.")
	case f.Description >= w:
		return invalid("Choose what it was, or skip it.")
	case f.DateOrder != "dmy" && f.DateOrder != "mdy":
		return invalid("Which comes first in the dates, the day or the month?")
	}
	return nil
}

// readBank reads a file's records by its format, in a wallet's currency
// and time zone. Rows that can't be read are said in res.Problems and left
// out; a row with no amount (a line about the balance, say) is skipped.
func readBank(rows [][]string, f BankFormat, sig string, exponent int, zone *time.Location, res *ImportResult) []bankRow {
	var out []bankRow
	seen := map[string]int{}
	for i := f.HeaderRow + 1; i < len(rows); i++ {
		row, line := rows[i], i+1
		date := cell(row, f.Date)
		d, ok := parseBankDate(date, f.DateOrder)
		if !ok {
			if date != "" && len(out) > 0 {
				addProblem(res, "line %d: date %q not understood", line, date)
			}
			continue // a heading, a total, a line about the balance
		}
		when, ok := d.in(zone)
		if !ok {
			addProblem(res, "line %d: date %q not understood", line, date)
			continue
		}
		var amount int64
		if f.Amount >= 0 {
			v, ok := parseMoney(cell(row, f.Amount), exponent)
			if !ok {
				if cell(row, f.Amount) != "" {
					addProblem(res, "line %d: amount not understood", line)
				}
				continue
			}
			amount = v
			if f.OutPositive {
				amount = -v
			}
		} else {
			o, okOut := parseMoney(cell(row, f.Out), exponent)
			n, okIn := parseMoney(cell(row, f.In), exponent)
			if !okOut && !okIn {
				if cell(row, f.Out)+cell(row, f.In) != "" {
					addProblem(res, "line %d: amount not understood", line)
				}
				continue
			}
			amount = abs64(n) - abs64(o)
		}
		if amount == 0 {
			continue
		}
		r := bankRow{line: line, when: when, allDay: !d.timed, kind: "expense", amount: -amount, payee: clip(tidyVpass(cell(row, f.Description)), maxName)}
		if amount > 0 {
			r.kind, r.amount = "income", amount
		}
		alike := strings.Join([]string{sig, when.Format(time.DateTime), PayeeKey(r.payee), strconv.FormatInt(amount, 10)}, "\x1f")
		sum := sha256.Sum256([]byte(alike + "\x1f" + strconv.Itoa(seen[alike])))
		seen[alike]++
		r.key = bankKeyPrefix + hex.EncodeToString(sum[:16])
		out = append(out, r)
	}
	return out
}

func abs64(v int64) int64 {
	if v < 0 {
		return -v
	}
	return v
}
