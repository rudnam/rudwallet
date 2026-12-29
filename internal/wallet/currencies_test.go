package wallet

import (
	"net/http/httptest"
	"testing"
)

func TestGuessCurrency(t *testing.T) {
	t.Parallel()
	for header, want := range map[string]string{
		"":                   "",
		"en-PH,fil-PH;q=0.9": "PHP",
		"fil":                "PHP",
		"ja":                 "JPY",
		"ja,en-US;q=0.9":     "JPY",
		"en,en-IN;q=0.9":     "INR",
		"en;q=0.5,de-DE":     "EUR",
		"en":                 "USD",
		"es-419":             "USD",
		"zh-Hant-TW":         "TWD",
		"sr_RS":              "RSD",
		"*":                  "USD",
		"en-XX,pt-BR;q=0.8":  "BRL",
		"bg-BG":              "EUR",
	} {
		r := httptest.NewRequest("GET", "/", nil)
		if header != "" {
			r.Header.Set("Accept-Language", header)
		}
		if got := GuessCurrency(r); got != want {
			t.Errorf("%q: %q, want %q", header, got, want)
		}
	}
}

func TestEveryCountryCurrencyIsOffered(t *testing.T) {
	t.Parallel()
	for country, c := range countryCurrency {
		if _, ok := Currencies[c]; !ok {
			t.Errorf("%s's %s isn't in Currencies", country, c)
		}
	}
	for lang, c := range languageCurrency {
		if _, ok := Currencies[c]; !ok {
			t.Errorf("%s's %s isn't in Currencies", lang, c)
		}
	}
}

func TestCurrencyExponentKeepsOfferedOnes(t *testing.T) {
	t.Parallel()
	// The currencies the apps offered before the full list: their exponents must not change.
	for c, want := range map[string]int{"JPY": 0, "USD": 2, "EUR": 2, "GBP": 2, "PHP": 2, "KRW": 0, "CNY": 2, "TWD": 2,
		"AUD": 2, "CAD": 2, "SGD": 2, "HKD": 2, "THB": 2, "INR": 2, "VND": 0, "CLP": 0, "KWD": 3, "xyz": 2} {
		if got := CurrencyExponent(c); got != want {
			t.Errorf("%s: %d, want %d", c, got, want)
		}
	}
}
