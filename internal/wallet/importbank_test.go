package wallet

import (
	"testing"
	"time"

	"golang.org/x/text/encoding/japanese"
)

// Statement files as banks around the world write them: which columns are
// guessed, and what the records become.
func TestBankFiles(t *testing.T) {
	t.Parallel()
	type rec struct {
		day    string
		kind   string
		amount int64
		payee  string
	}
	cases := []struct {
		name     string
		file     string
		exponent int
		// The guess, as columns: date, amount (or -1 with out and in), description.
		date, amount, out, in, desc int
		order                       string
		outPositive                 bool
		ambiguous, oneSign          bool
		want                        []rec
	}{
		{
			name: "US checking, month first", exponent: 2,
			file: "Details,Posting Date,Description,Amount,Type,Balance,Check or Slip #\n" +
				"DEBIT,12/31/2026,\"STARBUCKS STORE 123 SEATTLE WA\",-5.75,DEBIT_CARD,1234.56,,\n" +
				"CREDIT,12/15/2026,\"ACME PAYROLL\",2500.00,ACH_CREDIT,1240.31,,\n",
			date: 1, amount: 3, out: -1, in: -1, desc: 2, order: "mdy",
			want: []rec{{"2026-12-31", "expense", 575, "STARBUCKS STORE 123 SEATTLE WA"}, {"2026-12-15", "income", 250000, "ACME PAYROLL"}},
		},
		{
			name: "German, semicolons and decimal commas, after the account's lines", exponent: 2,
			file: "Kontonummer;DE12 3456\nZeitraum;01.12.2026 - 31.12.2026\n\n" +
				"Buchungstag;Valutadatum;Empfänger;Verwendungszweck;Betrag;Saldo\n" +
				"30.12.2026;30.12.2026;REWE Markt;Kartenzahlung;-1.234,56;5.000,00\n" +
				"01.12.2026;01.12.2026;Arbeitgeber GmbH;Gehalt;3.200,00;6.234,56\n",
			date: 0, amount: 4, out: -1, in: -1, desc: 2, order: "dmy",
			want: []rec{{"2026-12-30", "expense", 123456, "REWE Markt"}, {"2026-12-01", "income", 320000, "Arbeitgeber GmbH"}},
		},
		{
			name: "UK, money out and money in", exponent: 2,
			file: "Date,Description,Money Out,Money In,Balance\n" +
				"31/12/2026,TESCO STORES,12.50,,100.00\n" +
				"01/12/2026,SALARY,,2000.00,112.50\n",
			date: 0, amount: -1, out: 2, in: 3, desc: 1, order: "dmy",
			want: []rec{{"2026-12-31", "expense", 1250, "TESCO STORES"}, {"2026-12-01", "income", 200000, "SALARY"}},
		},
		{
			name: "a card's statement, what was spent without a sign, dates ambiguous", exponent: 2,
			file: "Date,Merchant,Amount\n03/04/2026,Corner Store,4.50\n05/06/2026,Noodle Bar,12.00\n",
			date: 0, amount: 2, out: -1, in: -1, desc: 1, order: "dmy", outPositive: true, ambiguous: true, oneSign: true,
			want: []rec{{"2026-04-03", "expense", 450, "Corner Store"}, {"2026-06-05", "expense", 1200, "Noodle Bar"}},
		},
		{
			name: "times in ISO, no header names", exponent: 2,
			file: "2026-12-01 10:22:00,Coffee,-3.20\n2026-12-02 18:05:00,Refund Shop,10.00\n",
			date: 0, amount: 2, out: -1, in: -1, desc: 1, order: "dmy",
			want: []rec{{"2026-12-01", "expense", 320, "Coffee"}, {"2026-12-02", "income", 1000, "Refund Shop"}},
		},
		{
			name: "Japanese, yen, money out and in", exponent: 0,
			file: "取引日,入出金先内容,出金金額(円),入金金額(円),残高(円)\n" +
				"20261201,ローソン,\"1,280\",,\"50,000\"\n20261225,給与,,\"300,000\",\"351,280\"\n",
			date: 0, amount: -1, out: 2, in: 3, desc: 1, order: "dmy",
			want: []rec{{"2026-12-01", "expense", 1280, "ローソン"}, {"2026-12-25", "income", 300000, "給与"}},
		},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			text, err := decodeText([]byte(c.file))
			if err != nil {
				t.Fatal(err)
			}
			rows, err := readTable(text)
			if err != nil {
				t.Fatal(err)
			}
			h := findHeader(rows)
			f := guessFormat(rows, h)
			if f.Date != c.date || f.Amount != c.amount || f.Out != c.out || f.In != c.in || f.Description != c.desc || f.DateOrder != c.order || f.OutPositive != c.outPositive {
				t.Fatalf("guessed %+v (header %d)", f, h)
			}
			if got := datesAmbiguous(rows[h+1:], f.Date); got != c.ambiguous {
				t.Errorf("ambiguous %v", got)
			}
			res := ImportResult{}
			got := readBank(rows, f, signature(rows, h), c.exponent, time.UTC, &res)
			if len(res.Problems) > 0 {
				t.Errorf("problems %v", res.Problems)
			}
			if len(got) != len(c.want) {
				t.Fatalf("rows %+v", got)
			}
			for i, w := range c.want {
				g := got[i]
				if g.when.Format(time.DateOnly) != w.day || g.kind != w.kind || g.amount != w.amount || g.payee != w.payee || g.key == "" {
					t.Errorf("row %d: %+v, want %+v", i, g, w)
				}
			}
		})
	}
}

func TestBankText(t *testing.T) {
	t.Parallel()
	sjis, _ := japanese.ShiftJIS.NewEncoder().Bytes([]byte("日付,金額\n2026/12/01,100\n"))
	if s, err := decodeText(sjis); err != nil || s != "日付,金額\n2026/12/01,100\n" {
		t.Errorf("Shift_JIS: %q %v", s, err)
	}
	utf16 := []byte{0xFF, 0xFE, 'a', 0, ',', 0, 'b', 0}
	if s, err := decodeText(utf16); err != nil || s != "a,b" {
		t.Errorf("UTF-16: %q %v", s, err)
	}
	for in, want := range map[string]int64{"-1,234.56": -123456, "1.234,56": 123456, "1 234,56": 123456, "(12.50)": -1250,
		"12.50-": -1250, "€12,50": 1250, "12.50 DR": -1250, "12.50 CR": 1250, "1,234": 123400, "$4": 400, "−3.20": -320} {
		if got, ok := parseMoney(in, 2); !ok || got != want {
			t.Errorf("%q: %d %v, want %d", in, got, ok, want)
		}
	}
	if got, ok := parseMoney("1,280", 0); !ok || got != 1280 {
		t.Errorf("yen: %d", got)
	}
	for _, s := range []string{"", "-", "Opening balance", "12.345.678,9.1"} {
		if _, ok := parseMoney(s, 2); ok {
			t.Errorf("%q read as money", s)
		}
	}
	for in, want := range map[string]string{"31 Dec 2026": "2026-12-31", "Dec 31, 2026": "2026-12-31", "2026年12月31日": "2026-12-31", "31.12.26": "2026-12-31", "20261231": "2026-12-31"} {
		d, ok := parseBankDate(in, "dmy")
		if tm, _ := d.in(time.UTC); !ok || tm.Format(time.DateOnly) != want {
			t.Errorf("%q: %+v %v", in, d, ok)
		}
	}
	if _, ok := parseBankDate("12/13/2026", "dmy"); ok {
		t.Error("month 13 read")
	}
}
