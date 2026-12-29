package wallet

import "testing"

// Every default category has a Japanese name, so a wallet set up in
// Japanese never gets an English one, and a new default can't be missed.
func TestJapaneseNames(t *testing.T) {
	t.Parallel()
	seen := map[string]bool{}
	for _, c := range defaultCategories {
		ja, ok := japaneseNames[c.Name]
		if !ok || ja == "" {
			t.Errorf("no Japanese name for %q", c.Name)
		}
		if seen[ja] {
			t.Errorf("%q is the Japanese name of two defaults", ja)
		}
		seen[ja] = true
	}
	if len(japaneseNames) != len(defaultCategories) {
		t.Errorf("%d Japanese names for %d defaults", len(japaneseNames), len(defaultCategories))
	}
}

func TestDefaultsInEitherLanguage(t *testing.T) {
	t.Parallel()
	ja := []Category{{ID: 1, Name: "食費", Kind: "expense"}, {ID: 2, Name: "給与", Kind: "income"}}
	if id := findCategory(ja, "expense", "Food & Drinks"); id == nil || *id != 1 {
		t.Error("Food & Drinks didn't find 食費")
	}
	missing := missingDefaults(ja)
	for _, c := range missing {
		if c.Name == "食費" || c.Name == "Food & Drinks" || c.Name == "給与" {
			t.Errorf("%q is offered though the wallet has it", c.Name)
		}
		if _, english := japaneseNames[c.Name]; english {
			t.Errorf("%q is offered in English to a Japanese wallet", c.Name)
		}
	}
	// Food & Drinks' subcategories are offered under 食費, and Salary's under
	// 給与; the other main categories' wait until the wallet has those.
	want := 0
	for _, d := range defaultCategories {
		if p := defaultParents[d.Name]; d.Name != "Food & Drinks" && d.Name != "Salary" && (p == "" || p == "Food & Drinks" || p == "Salary") {
			want++
		}
	}
	if len(missing) != want {
		t.Errorf("%d missing, want %d", len(missing), want)
	}
	for _, c := range missing {
		if c.Name == "外食" && (c.ParentID == nil || *c.ParentID != 1) {
			t.Errorf("外食 isn't offered under 食費: %+v", c)
		}
		if c.Name == "家賃" {
			t.Error("家賃 is offered though the wallet has no 住居費")
		}
	}
}

// A newer default's broader one is a default too, of the same kind, and a
// wallet set up before the newer one existed is offered the broader one.
func TestBroaderDefaults(t *testing.T) {
	t.Parallel()
	kinds := map[string]string{}
	for _, c := range defaultCategories {
		kinds[c.Name] = c.Kind
	}
	for narrow, broad := range broaderDefaults {
		if kinds[narrow] == "" || kinds[narrow] != kinds[broad] {
			t.Errorf("%q -> %q: not two defaults of one kind", narrow, broad)
		}
	}
	// A subcategory comes after its main category, which is a main one of its kind.
	seen := map[string]bool{}
	for _, c := range defaultCategories {
		if p, ok := defaultParents[c.Name]; ok {
			if !seen[p] || kinds[p] != c.Kind || defaultParents[p] != "" {
				t.Errorf("%q is under %q, which isn't a main category of its kind before it", c.Name, p)
			}
		}
		seen[c.Name] = true
	}
	for sub := range defaultParents {
		if kinds[sub] == "" {
			t.Errorf("%q has a main category but isn't a default", sub)
		}
	}
	old := []Category{{ID: 1, Name: "買い物", Kind: "expense"}, {ID: 2, Name: "Other income", Kind: "income"}}
	g := ImportCategory{Kind: "expense"}
	suggestNamed(old, &g, "Clothing")
	if g.CategoryID == nil || *g.CategoryID != 1 {
		t.Errorf("Clothing in an older wallet: %+v", g)
	}
	g = ImportCategory{Kind: "income"}
	suggestNamed(old, &g, "Sold items")
	if g.CategoryID == nil || *g.CategoryID != 2 {
		t.Errorf("Sold items in an older wallet: %+v", g)
	}
	withOther := append(old, Category{ID: 4, Name: "Other", Kind: "expense"})
	g = ImportCategory{Kind: "expense"}
	suggestNamed(withOther, &g, "Lent out")
	if g.CategoryID == nil || *g.CategoryID != 4 {
		t.Errorf("Lent out in an older wallet: %+v", g)
	}
	g = ImportCategory{Kind: "income"}
	suggestNamed(old, &g, "Paid back to me")
	if g.CategoryID == nil || *g.CategoryID != 2 {
		t.Errorf("Paid back to me in an older wallet: %+v", g)
	}
	g = ImportCategory{Kind: "expense"}
	suggestNamed(nil, &g, "Pets")
	if g.CategoryID != nil || g.NewName != "Pets" {
		t.Errorf("Pets in an empty wallet: %+v", g)
	}
	if got := guessCategory("expense", "UNIQLO 渋谷店", ""); got != "Clothing" {
		t.Errorf("UNIQLO: %q", got)
	}
	if got := guessCategory("expense", "スターバックス 渋谷店", ""); got != "Eating out" {
		t.Errorf("Starbucks: %q", got)
	}
	g = ImportCategory{Kind: "expense"}
	suggestNamed([]Category{{ID: 3, Name: "Shopping", Kind: "expense"}}, &g, "Pets")
	if g.CategoryID == nil || *g.CategoryID != 3 {
		t.Errorf("Pets in a wallet without Family: %+v", g)
	}
	if got := guessCategory("expense", "NETFLIX.COM", ""); got != "Streaming & games" {
		t.Errorf("Netflix: %q", got)
	}
}
