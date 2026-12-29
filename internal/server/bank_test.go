package server_test

import (
	"testing"

	"github.com/rudnam/wallet-app/internal/wallet"
)

// Any bank's statement file: the columns are guessed and shown, the user
// confirms them once, and the next file laid out the same way is read at
// once, its rows imported before left alone.
func TestBankFileImport(t *testing.T) {
	t.Parallel()
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	if code := c.do("PUT", "/api/settings", map[string]any{"currency": "GBP"}, nil); code != 200 {
		t.Fatalf("settings: %d", code)
	}
	december := "Date,Description,Money Out,Money In,Balance\n" +
		"31/12/2026,TESCO STORES,12.50,,100.00\n" +
		"01/12/2026,SALARY,,2000.00,112.50\n"

	var p wallet.BankPreview
	if code := c.send("/api/import/bank?preview=1", "text/csv", []byte(december), nil, &p); code != 200 {
		t.Fatalf("preview: %d", code)
	}
	f := p.Format
	if p.Source != "" || p.File.Saved || f.Date != 0 || f.Out != 2 || f.In != 3 || f.Description != 1 || p.New != 2 ||
		len(p.File.Columns) != 5 || p.File.Columns[2] != "Money Out" || len(p.File.Sample) != 2 || len(p.Methods) != 1 {
		t.Fatalf("preview %+v", p)
	}

	// A format that doesn't fit the file is said plainly.
	bad := f
	bad.Date = 9
	var refused struct{ Error string }
	if code := c.do("POST", "/api/import/bank?preview=1", map[string]any{"csv": december, "format": bad}, &refused); code != 400 || refused.Error != "Choose the date's column." {
		t.Errorf("bad format: %d %+v", code, refused)
	}

	var res wallet.ImportResult
	if code := c.do("POST", "/api/import/bank", map[string]any{
		"csv": december, "format": f, "accounts": []map[string]any{{"name": "file", "account_id": 0, "new_name": "Barclays"}},
	}, &res); code != 200 || res.Imported != 2 || res.AccountsCreated != 1 || res.BatchID == nil {
		t.Fatalf("import: %d %+v", code, res)
	}
	var tesco wallet.Transaction
	for _, r := range records(t, c) {
		if r.Payee == "TESCO STORES" {
			tesco = r
		}
	}
	if tesco.Amount != 1250 || tesco.Kind != "expense" || tesco.OccurredAt.Format("2006-01-02") != "2026-12-31" {
		t.Errorf("record %+v", tesco)
	}

	// The next statement, overlapping: known by its header, into the same account; only what's new is added.
	january := "Date,Description,Money Out,Money In,Balance\n" +
		"31/12/2026,TESCO STORES,12.50,,100.00\n" +
		"02/01/2027,CORNER CAFE,3.20,,96.80\n"
	if code := c.send("/api/import/bank?preview=1", "text/csv", []byte(january), nil, &p); code != 200 {
		t.Fatalf("preview again: %d", code)
	}
	if !p.File.Saved || p.New != 1 || p.Duplicates != 1 || p.Methods[0].AccountID == nil || *p.Methods[0].AccountID != tesco.AccountID {
		t.Errorf("next preview %+v", p)
	}
	if code := c.do("POST", "/api/import/bank", map[string]any{"csv": january}, &res); code != 200 || res.Imported != 1 || res.Duplicates != 1 {
		t.Errorf("next import: %d %+v", code, res)
	}

	// Another user has none of it.
	other := newClient(t, ts)
	other.signup("b@example.com")
	other.do("PUT", "/api/settings", map[string]any{"currency": "GBP"}, nil)
	other.send("/api/import/bank?preview=1", "text/csv", []byte(january), nil, &p)
	if p.File.Saved || p.Methods[0].AccountID != nil {
		t.Errorf("another user's preview %+v", p)
	}

	// A file RudWallet has its own import for is named, to import there.
	bb := "account;category;currency;amount;ref_currency_amount;type;payment_type;payment_type_local;note;date;gps_latitude;gps_longitude;gps_accuracy_in_meters;warranty_in_month;transfer;payee;labels;envelope_id;custom_category\n" +
		"Cash;Food;GBP;-4.50;-4.50;Expenses;CASH;Cash;;2026-12-01 10:00:00;;;;0;false;Pret;;1000;false\n"
	if code := c.send("/api/import/bank?preview=1", "text/csv", []byte(bb), nil, &p); code != 200 || p.Source != "budgetbakers" {
		t.Errorf("BudgetBakers file: %d %q", code, p.Source)
	}
}
