// Package wallet is the money tracker: accounts, categories, records
// (transactions), budgets, and the user's settings. The phone's payment
// notifications arrive through internal/notify, which creates records here
// with CreateFromNotification.
package wallet

import (
	"context"
	"database/sql"
	"errors"
	"strings"
	"time"
)

// Store scopes every query by user ID, so one user can never read or change
// another user's data.
type Store struct{ db *sql.DB }

func NewStore(conn *sql.DB) *Store { return &Store{db: conn} }

type Settings struct {
	Currency string `json:"currency"`
	// CurrencyExponent is how many decimal places amounts have: an amount of
	// 1250 is 1250 yen, or 12.50 dollars.
	CurrencyExponent int `json:"currency_exponent"`
	// CurrencyChosen: the user chose the currency (or has records in it),
	// rather than kept the one guessed from their language. Until then the
	// app asks them for it.
	CurrencyChosen   bool   `json:"currency_chosen"`
	AutoConfirm      bool   `json:"auto_confirm"`
	DefaultAccountID *int64 `json:"default_account_id"`
}

type Account struct {
	ID             int64  `json:"id"`
	Name           string `json:"name"`
	Kind           string `json:"kind"`
	InitialBalance int64  `json:"initial_balance"`
	// Balance counts confirmed records only. For an investment account it is
	// what it's worth (investments.go).
	Balance  int64  `json:"balance"`
	Color    string `json:"color"`
	Archived bool   `json:"archived"`
}

type Category struct {
	ID    int64  `json:"id"`
	Name  string `json:"name"`
	Kind  string `json:"kind"`
	Icon  string `json:"icon"`
	Color string `json:"color"`
	// ParentID is the main category a subcategory is under; null for a main
	// category. Categories are one level deep, and a subcategory has its
	// main category's kind.
	ParentID *int64 `json:"parent_id"`
}

type Transaction struct {
	ID            int64     `json:"id"`
	Kind          string    `json:"kind"`
	Amount        int64     `json:"amount"`
	AccountID     int64     `json:"account_id"`
	ToAccountID   *int64    `json:"to_account_id"`
	CategoryID    *int64    `json:"category_id"`
	OccurredAt    time.Time `json:"occurred_at"`
	Payee         string    `json:"payee"`
	Note          string    `json:"note"`
	Status        string    `json:"status"`
	Source        string    `json:"source"`
	SourceLabel   string    `json:"source_label"`
	DuplicateOfID *int64    `json:"duplicate_of_id"`
	CreatedAt     time.Time `json:"created_at"`
	// FundID is what a transfer into an investment account bought, or one out
	// of it sold, and Units how many of it, if that's known (investments.go).
	FundID *int64 `json:"fund_id"`
	Units  *int64 `json:"units"`
	// Tags are the user's own labels, in the order they added them; never nil.
	Tags []string `json:"tags"`
	// SuggestedCategoryID is a category to offer for a record waiting for a
	// check without one (see suggestCategories); only GET /api/transactions
	// sends it.
	SuggestedCategoryID *int64 `json:"suggested_category_id,omitempty"`
	// GuessedCategoryIDs are up to three categories to offer for a record
	// waiting for a check, the likeliest first; sent as SuggestedCategoryID is.
	GuessedCategoryIDs []int64 `json:"guessed_category_ids,omitempty"`
	// ClientID is the app's own name for a new record (see Create); never sent back.
	ClientID string `json:"-"`
	// KeepFund: whoever changes the record didn't mention its fund (older
	// apps don't know them), so it keeps the one it has if that still fits.
	KeepFund bool `json:"-"`
}

type Budget struct {
	ID         int64  `json:"id"`
	Name       string `json:"name"`
	CategoryID *int64 `json:"category_id"`
	Amount     int64  `json:"amount"`
}

// Overview is everything the app needs on start-up.
type Overview struct {
	Settings Settings  `json:"settings"`
	Accounts []Account `json:"accounts"`
	// Funds are what the investment accounts hold.
	Funds       []Fund     `json:"funds"`
	Categories  []Category `json:"categories"`
	ReviewCount int        `json:"review_count"`
	// SetAsideCount is how many possible duplicates are set aside
	// (GET /api/transactions/duplicates).
	SetAsideCount int `json:"set_aside_count"`
}

var (
	accountKinds = []string{"cash", "bank", "credit_card", "e_money", "savings", kindInvestment, "other"}

	// defaultCategories are every new user's categories, each main one
	// followed by its subcategories (defaultParents). Icons are glyph keys
	// (web/src/components/Icon.tsx); older users' defaults store emoji, which
	// the app shows as the same glyphs. A subcategory wears its main
	// category's colour. Users who signed up before one was added can add it
	// later (MissingDefaults).
	defaultCategories = []Category{
		{Name: "Food & Drinks", Kind: "expense", Icon: "food", Color: "#d9534f"},
		{Name: "Groceries", Kind: "expense", Icon: "grocery", Color: "#d9534f"},
		{Name: "Eating out", Kind: "expense", Icon: "dining", Color: "#d9534f"},
		{Name: "Convenience stores", Kind: "expense", Icon: "store", Color: "#d9534f"},
		{Name: "Delivery", Kind: "expense", Icon: "delivery", Color: "#d9534f"},
		{Name: "Shopping", Kind: "expense", Icon: "shopping", Color: "#c9a227"},
		{Name: "Daily goods", Kind: "expense", Icon: "clean", Color: "#c9a227"},
		{Name: "Clothing", Kind: "expense", Icon: "clothes", Color: "#c9a227"},
		{Name: "Electronics", Kind: "expense", Icon: "laptop", Color: "#c9a227"},
		{Name: "Furniture & home", Kind: "expense", Icon: "sofa", Color: "#c9a227"},
		{Name: "Housing", Kind: "expense", Icon: "home", Color: "#8a5cc2"},
		{Name: "Rent", Kind: "expense", Icon: "key", Color: "#8a5cc2"},
		{Name: "Management fees", Kind: "expense", Icon: "building", Color: "#8a5cc2"},
		{Name: "Repairs", Kind: "expense", Icon: "wrench", Color: "#8a5cc2"},
		{Name: "Bills & Utilities", Kind: "expense", Icon: "bills", Color: "#6d6fc4"},
		{Name: "Electricity & gas", Kind: "expense", Icon: "bolt", Color: "#6d6fc4"},
		{Name: "Water", Kind: "expense", Icon: "water", Color: "#6d6fc4"},
		{Name: "Phone & Internet", Kind: "expense", Icon: "phone", Color: "#6d6fc4"},
		{Name: "Transport", Kind: "expense", Icon: "route", Color: "#3b82c4"},
		{Name: "Public transport", Kind: "expense", Icon: "transit", Color: "#3b82c4"},
		{Name: "Taxi", Kind: "expense", Icon: "taxi", Color: "#3b82c4"},
		{Name: "Car", Kind: "expense", Icon: "car", Color: "#3b82c4"},
		{Name: "Health", Kind: "expense", Icon: "health", Color: "#2aa198"},
		{Name: "Medical", Kind: "expense", Icon: "medical", Color: "#2aa198"},
		{Name: "Pharmacy", Kind: "expense", Icon: "pill", Color: "#2aa198"},
		{Name: "Personal care", Kind: "expense", Icon: "beauty", Color: "#2aa198"},
		{Name: "Sport & Fitness", Kind: "expense", Icon: "sport", Color: "#2aa198"},
		{Name: "Entertainment", Kind: "expense", Icon: "fun", Color: "#d6619b"},
		{Name: "Hobbies", Kind: "expense", Icon: "palette", Color: "#d6619b"},
		{Name: "Outings & events", Kind: "expense", Icon: "ticket", Color: "#d6619b"},
		{Name: "Streaming & games", Kind: "expense", Icon: "play", Color: "#d6619b"},
		{Name: "Travel", Kind: "expense", Icon: "luggage", Color: "#1f9bd1"},
		{Name: "Trip transport", Kind: "expense", Icon: "travel", Color: "#1f9bd1"},
		{Name: "Hotels", Kind: "expense", Icon: "bed", Color: "#1f9bd1"},
		{Name: "Tours & activities", Kind: "expense", Icon: "camera", Color: "#1f9bd1"},
		{Name: "Family", Kind: "expense", Icon: "family", Color: "#d99a2b"},
		{Name: "Kids", Kind: "expense", Icon: "kids", Color: "#d99a2b"},
		{Name: "Pets", Kind: "expense", Icon: "pet", Color: "#d99a2b"},
		{Name: "Family support", Kind: "expense", Icon: "care", Color: "#d99a2b"},
		{Name: "Education", Kind: "expense", Icon: "cap", Color: "#5b4a8a"},
		{Name: "Courses & lessons", Kind: "expense", Icon: "pencil", Color: "#5b4a8a"},
		{Name: "Books & materials", Kind: "expense", Icon: "school", Color: "#5b4a8a"},
		{Name: "Exams", Kind: "expense", Icon: "exam", Color: "#5b4a8a"},
		{Name: "Insurance", Kind: "expense", Icon: "shield", Color: "#4a6f8a"},
		{Name: "Life & health insurance", Kind: "expense", Icon: "health", Color: "#4a6f8a"},
		{Name: "Home insurance", Kind: "expense", Icon: "home", Color: "#4a6f8a"},
		{Name: "Car insurance", Kind: "expense", Icon: "car", Color: "#4a6f8a"},
		{Name: "Gifts & Donations", Kind: "expense", Icon: "gift", Color: "#c96442"},
		{Name: "Gifts", Kind: "expense", Icon: "gift", Color: "#c96442"},
		{Name: "Ceremonies", Kind: "expense", Icon: "envelope", Color: "#c96442"},
		{Name: "Donations", Kind: "expense", Icon: "donate", Color: "#c96442"},
		{Name: "Taxes & Fees", Kind: "expense", Icon: "receipt", Color: "#8c7b5e"},
		{Name: "Taxes", Kind: "expense", Icon: "bank", Color: "#8c7b5e"},
		{Name: "Pension & social insurance", Kind: "expense", Icon: "umbrella", Color: "#8c7b5e"},
		{Name: "Bank & card fees", Kind: "expense", Icon: "card", Color: "#8c7b5e"},
		{Name: "Savings & transfers", Kind: "expense", Icon: "savings", Color: "#3d8b6e"},
		{Name: "Savings", Kind: "expense", Icon: "savings", Color: "#3d8b6e"},
		{Name: "Investing", Kind: "expense", Icon: "growth", Color: "#3d8b6e"},
		{Name: "Remittances", Kind: "expense", Icon: "globe", Color: "#3d8b6e"},
		{Name: "Loans & paybacks", Kind: "expense", Icon: "swap", Color: "#8a6d3b"},
		{Name: "Lent out", Kind: "expense", Icon: "lend", Color: "#8a6d3b"},
		{Name: "Paying back", Kind: "expense", Icon: "return", Color: "#8a6d3b"},
		{Name: "Split bills", Kind: "expense", Icon: "split", Color: "#8a6d3b"},
		{Name: "Other", Kind: "expense", Icon: "other", Color: "#7a7f7c"},
		{Name: "Salary", Kind: "income", Icon: "salary", Color: "#2f9e5b"},
		{Name: "Bonus", Kind: "income", Icon: "medal", Color: "#2f9e5b"},
		{Name: "Reimbursements", Kind: "income", Icon: "receipt", Color: "#2f9e5b"},
		{Name: "Side income", Kind: "income", Icon: "laptop", Color: "#2b7d8c"},
		{Name: "Freelance & gigs", Kind: "income", Icon: "laptop", Color: "#2b7d8c"},
		{Name: "Sold items", Kind: "income", Icon: "tag", Color: "#2b7d8c"},
		{Name: "Investments", Kind: "income", Icon: "growth", Color: "#2a8a8a"},
		{Name: "Interest", Kind: "income", Icon: "percent", Color: "#2a8a8a"},
		{Name: "Dividends", Kind: "income", Icon: "pie", Color: "#2a8a8a"},
		{Name: "Capital gains", Kind: "income", Icon: "growth", Color: "#2a8a8a"},
		{Name: "Refunds & rewards", Kind: "income", Icon: "return", Color: "#b08a3e"},
		{Name: "Points & cashback", Kind: "income", Icon: "card", Color: "#b08a3e"},
		{Name: "Refunds", Kind: "income", Icon: "return", Color: "#b08a3e"},
		{Name: "Tax refunds", Kind: "income", Icon: "bank", Color: "#b08a3e"},
		{Name: "Gifts & benefits", Kind: "income", Icon: "gift", Color: "#c96490"},
		{Name: "Gifts & family money", Kind: "income", Icon: "envelope", Color: "#c96490"},
		{Name: "Government benefits", Kind: "income", Icon: "bank", Color: "#c96490"},
		{Name: "Paybacks & borrowing", Kind: "income", Icon: "swap", Color: "#8a6d3b"},
		{Name: "Paid back to me", Kind: "income", Icon: "return", Color: "#8a6d3b"},
		{Name: "Borrowed", Kind: "income", Icon: "borrow", Color: "#8a6d3b"},
		{Name: "Split bill shares", Kind: "income", Icon: "split", Color: "#8a6d3b"},
		{Name: "Other income", Kind: "income", Icon: "money", Color: "#5aa469"},
	}

	// defaultParents are the default subcategories' main categories, by
	// English name. A main category comes before its subcategories above.
	// Each subcategory is a place nothing else fits (no "Cafés" beside
	// "Eating out"): two to four per main category, none for the
	// catch-alls Other and Other income (TestDefaultTree).
	defaultParents = map[string]string{
		"Groceries": "Food & Drinks", "Eating out": "Food & Drinks", "Convenience stores": "Food & Drinks", "Delivery": "Food & Drinks",
		"Daily goods": "Shopping", "Clothing": "Shopping", "Electronics": "Shopping", "Furniture & home": "Shopping",
		"Rent": "Housing", "Management fees": "Housing", "Repairs": "Housing",
		"Electricity & gas": "Bills & Utilities", "Water": "Bills & Utilities", "Phone & Internet": "Bills & Utilities",
		"Public transport": "Transport", "Taxi": "Transport", "Car": "Transport",
		"Medical": "Health", "Pharmacy": "Health", "Personal care": "Health", "Sport & Fitness": "Health",
		"Hobbies": "Entertainment", "Outings & events": "Entertainment", "Streaming & games": "Entertainment",
		"Trip transport": "Travel", "Hotels": "Travel", "Tours & activities": "Travel",
		"Kids": "Family", "Pets": "Family", "Family support": "Family",
		"Courses & lessons": "Education", "Books & materials": "Education", "Exams": "Education",
		"Life & health insurance": "Insurance", "Home insurance": "Insurance", "Car insurance": "Insurance",
		"Gifts": "Gifts & Donations", "Ceremonies": "Gifts & Donations", "Donations": "Gifts & Donations",
		"Taxes": "Taxes & Fees", "Pension & social insurance": "Taxes & Fees", "Bank & card fees": "Taxes & Fees",
		"Savings": "Savings & transfers", "Investing": "Savings & transfers", "Remittances": "Savings & transfers",
		"Lent out": "Loans & paybacks", "Paying back": "Loans & paybacks", "Split bills": "Loans & paybacks",
		"Bonus": "Salary", "Reimbursements": "Salary",
		"Freelance & gigs": "Side income", "Sold items": "Side income",
		"Interest": "Investments", "Dividends": "Investments", "Capital gains": "Investments",
		"Points & cashback": "Refunds & rewards", "Refunds": "Refunds & rewards", "Tax refunds": "Refunds & rewards",
		"Gifts & family money": "Gifts & benefits", "Government benefits": "Gifts & benefits",
		"Paid back to me": "Paybacks & borrowing", "Borrowed": "Paybacks & borrowing", "Split bill shares": "Paybacks & borrowing",
	}

	// japaneseNames are the defaults' names in a wallet set up in Japanese,
	// by English name. Every default needs one (TestJapaneseNames).
	japaneseNames = map[string]string{
		"Food & Drinks": "食費", "Groceries": "食料品", "Eating out": "外食", "Convenience stores": "コンビニ", "Delivery": "デリバリー",
		"Shopping": "買い物", "Daily goods": "日用品", "Clothing": "衣服", "Electronics": "家電・ガジェット", "Furniture & home": "家具・インテリア",
		"Housing": "住居費", "Rent": "家賃", "Management fees": "管理費・共益費", "Repairs": "修繕",
		"Bills & Utilities": "水道光熱費", "Electricity & gas": "電気・ガス", "Water": "水道", "Phone & Internet": "通信費",
		"Transport": "交通費", "Public transport": "電車・バス", "Taxi": "タクシー", "Car": "車",
		"Health": "医療費", "Medical": "病院", "Pharmacy": "薬・ドラッグストア", "Personal care": "美容・身だしなみ", "Sport & Fitness": "スポーツ・フィットネス",
		"Entertainment": "娯楽", "Hobbies": "趣味", "Outings & events": "お出かけ・イベント", "Streaming & games": "動画・音楽・ゲーム",
		"Travel": "旅行", "Trip transport": "旅行の交通費", "Hotels": "宿泊", "Tours & activities": "観光・アクティビティ",
		"Family": "家族", "Kids": "子ども", "Pets": "ペット", "Family support": "仕送り",
		"Education": "教育・教養", "Courses & lessons": "講座・習い事", "Books & materials": "書籍・教材", "Exams": "資格・検定",
		"Insurance": "保険", "Life & health insurance": "生命・医療保険", "Home insurance": "火災・地震保険", "Car insurance": "自動車保険",
		"Gifts & Donations": "贈り物・寄付", "Gifts": "プレゼント", "Ceremonies": "冠婚葬祭", "Donations": "寄付",
		"Taxes & Fees": "税金・手数料", "Taxes": "税金", "Pension & social insurance": "年金・社会保険", "Bank & card fees": "振込・カード手数料",
		"Savings & transfers": "貯金・送金", "Savings": "貯金", "Investing": "投資・積立", "Remittances": "海外送金",
		"Loans & paybacks": "貸し借り", "Lent out": "貸したお金", "Paying back": "借りたお金の返済", "Split bills": "割り勘・立替",
		"Other":  "その他",
		"Salary": "給与", "Bonus": "賞与", "Reimbursements": "立替精算",
		"Side income": "副業", "Freelance & gigs": "業務委託・単発の仕事", "Sold items": "売却・フリマ",
		"Investments": "投資収入", "Interest": "利息", "Dividends": "配当", "Capital gains": "売却益",
		"Refunds & rewards": "返金・還元", "Points & cashback": "ポイント・還元", "Refunds": "返金", "Tax refunds": "還付金",
		"Gifts & benefits": "お祝い・給付", "Gifts & family money": "お祝い・仕送り", "Government benefits": "給付金",
		"Paybacks & borrowing": "貸し借りの受取", "Paid back to me": "返してもらったお金", "Borrowed": "借りたお金", "Split bill shares": "割り勘の受取",
		"Other income": "その他の収入",
	}

	// formerNames are names a default had before, in English or Japanese,
	// by its name now: a wallet with one has that default, under the old name.
	formerNames = map[string]string{
		"Restaurants": "Eating out", "Household": "Daily goods", "Flights": "Trip transport", "航空券": "Trip transport",
		"Going out": "Outings & events", "交際費": "Outings & events",
		"Interest & Dividends": "Investments", "利息・配当": "Investments",
		"Rewards & Cashback": "Points & cashback", "Gifts received": "Gifts & family money", "お祝い・贈与": "Gifts & family money",
	}
)

// localName is a default category's name in lang ("en" or "ja").
func localName(english, lang string) string {
	if j, ok := japaneseNames[english]; ok && lang == "ja" {
		return j
	}
	return english
}

// defaultName is the English name of the default category name is, in
// either language or by a former name (ignoring case); "" if none.
func defaultName(name string) string {
	for en, ja := range japaneseNames {
		if strings.EqualFold(name, en) || name == ja {
			return en
		}
	}
	for old, en := range formerNames {
		if strings.EqualFold(name, old) {
			return en
		}
	}
	return ""
}

// sameDefault: a and b name the same default category, in either language
// or by a former name.
func sameDefault(a, b string) bool {
	d := defaultName(a)
	return d != "" && d == defaultName(b)
}

// walletLanguage is "ja" for a wallet whose categories are named in
// Japanese (set up while the app was in Japanese), else "en".
func walletLanguage(cats []Category) string {
	for _, c := range cats {
		for _, ja := range japaneseNames {
			if c.Name == ja {
				return "ja"
			}
		}
	}
	return "en"
}

// DefaultCategoryNames are the names a new wallet's categories get in lang,
// in the same order as in English, so a category can be found by its
// English name: DefaultCategoryNames("ja")[i] is DefaultCategoryNames("en")[i].
func DefaultCategoryNames(lang string) []string {
	names := make([]string, len(defaultCategories))
	for i, c := range defaultCategories {
		names[i] = localName(c.Name, lang)
	}
	return names
}

// cashName is the name of the account every wallet starts with.
var cashName = map[string]string{"en": "Cash", "ja": "現金"}

// setUp creates the user's settings, default categories and a Cash account
// the first time they open the wallet. It is safe to call on every request.
func (s *Store) setUp(ctx context.Context, userID int64) error {
	return s.SetUp(ctx, userID, "en", "")
}

// SetUp is setUp naming the categories and the Cash account in lang ("en"
// or "ja"), in currency (empty for the table's default), for when the app
// opens the wallet for the first time, or a demo starts.
func (s *Store) SetUp(ctx context.Context, userID int64, lang, currency string) error {
	// Read first: a write transaction would wait for any other to end, on
	// every page the app opens.
	var done bool
	if err := s.db.QueryRowContext(ctx,
		`SELECT EXISTS (SELECT 1 FROM user_settings WHERE user_id = $1)`, userID).Scan(&done); err != nil || done {
		return err
	}
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()
	res, err := tx.ExecContext(ctx,
		`INSERT INTO user_settings (user_id, currency) VALUES ($1, COALESCE(NULLIF($2, ''), 'JPY')) ON CONFLICT DO NOTHING`, userID, currency)
	if err != nil {
		return err
	}
	if n, _ := res.RowsAffected(); n == 0 {
		return nil // set up by another request meanwhile
	}
	ids := map[string]int64{} // by English name
	for _, c := range defaultCategories {
		var parent *int64
		if p, ok := defaultParents[c.Name]; ok {
			id := ids[p]
			parent = &id
		}
		var id int64
		if err := tx.QueryRowContext(ctx,
			`INSERT INTO categories (user_id, name, kind, icon, color, parent_id) VALUES ($1, $2, $3, $4, $5, $6) RETURNING id`,
			userID, localName(c.Name, lang), c.Kind, c.Icon, c.Color, parent).Scan(&id); err != nil {
			return err
		}
		ids[c.Name] = id
	}
	cash, ok := cashName[lang]
	if !ok {
		cash = cashName["en"]
	}
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO wallet_accounts (user_id, name, kind) VALUES ($1, $2, 'cash')`, userID, cash); err != nil {
		return err
	}
	return tx.Commit()
}

// Overview sets the user up if needed and returns their settings, accounts
// (with balances), categories, and how many records await review.
func (s *Store) Overview(ctx context.Context, userID int64) (Overview, error) {
	if err := s.setUp(ctx, userID); err != nil {
		return Overview{}, err
	}
	var o Overview
	var err error
	if o.Settings, err = s.Settings(ctx, userID); err != nil {
		return o, err
	}
	if o.Accounts, err = s.Accounts(ctx, userID); err != nil {
		return o, err
	}
	if o.Funds, err = s.Funds(ctx, userID); err != nil {
		return o, err
	}
	if o.Categories, err = s.Categories(ctx, userID); err != nil {
		return o, err
	}
	err = s.db.QueryRowContext(ctx,
		`SELECT count(*) FROM transactions WHERE user_id = $1 AND status = 'review'`, userID).Scan(&o.ReviewCount)
	if err != nil {
		return o, err
	}
	o.SetAsideCount, err = s.SetAsideCount(ctx, userID)
	return o, err
}

func (s *Store) Settings(ctx context.Context, userID int64) (Settings, error) {
	if err := s.setUp(ctx, userID); err != nil {
		return Settings{}, err
	}
	var st Settings
	var def sql.NullInt64
	err := s.db.QueryRowContext(ctx,
		`SELECT currency, auto_confirm, default_account_id,
		        currency_chosen OR EXISTS (SELECT 1 FROM transactions t WHERE t.user_id = $1)
		   FROM user_settings WHERE user_id = $1`, userID).
		Scan(&st.Currency, &st.AutoConfirm, &def, &st.CurrencyChosen)
	if def.Valid {
		st.DefaultAccountID = &def.Int64
	}
	st.CurrencyExponent = CurrencyExponent(st.Currency)
	return st, err
}

// InUse says whether the wallet has any records.
func (s *Store) InUse(ctx context.Context, userID int64) (used bool, err error) {
	err = s.db.QueryRowContext(ctx, `SELECT EXISTS (SELECT 1 FROM transactions WHERE user_id = $1)`, userID).Scan(&used)
	return used, err
}

// ErrCurrencyLocked: the currency can't change once there are records,
// because their amounts are in it.
var ErrCurrencyLocked = errors.New("currency locked")

func (s *Store) UpdateSettings(ctx context.Context, userID int64, st Settings) error {
	if err := s.setUp(ctx, userID); err != nil {
		return err
	}
	if st.DefaultAccountID != nil {
		if _, err := s.account(ctx, userID, *st.DefaultAccountID); err != nil {
			return err
		}
	}
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()
	var current string
	if err := tx.QueryRowContext(ctx, `SELECT currency FROM user_settings WHERE user_id = $1`, userID).Scan(&current); err != nil {
		return err
	}
	if current != st.Currency {
		var hasRecords bool
		if err := tx.QueryRowContext(ctx,
			`SELECT EXISTS (SELECT 1 FROM transactions WHERE user_id = $1)`, userID).Scan(&hasRecords); err != nil {
			return err
		}
		if hasRecords {
			return ErrCurrencyLocked
		}
	}
	if _, err := tx.ExecContext(ctx,
		`UPDATE user_settings SET currency = $2, auto_confirm = $3, default_account_id = $4, currency_chosen = true WHERE user_id = $1`,
		userID, st.Currency, st.AutoConfirm, st.DefaultAccountID); err != nil {
		return err
	}
	return tx.Commit()
}
