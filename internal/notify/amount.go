package notify

import (
	"regexp"
	"slices"
	"strconv"
	"strings"
	"unicode"
	"unicode/utf8"

	"github.com/rudnam/wallet-app/internal/wallet"
)

// symbols are the currency signs a payment notification may show an amount
// with, and the currencies each may mean, the usual one first. A sign several
// currencies share ($, ¥, kr) means the wallet's own currency when it is one
// of them: "$4.50" is Canadian dollars to someone whose wallet is in CAD.
var symbols = map[string][]string{
	"$":   {"USD", "CAD", "AUD", "NZD", "SGD", "HKD", "TWD", "MXN", "ARS", "CLP", "COP", "UYU", "BSD", "BBD", "BZD", "BMD", "BND", "FJD", "GYD", "JMD", "KYD", "LRD", "NAD", "SBD", "SRD", "TTD", "XCD", "CUP", "DOP"},
	"US$": {"USD"}, "U$S": {"USD"},
	"C$": {"CAD", "NIO"}, "CA$": {"CAD"},
	"A$": {"AUD"}, "AU$": {"AUD"},
	"NZ$": {"NZD"}, "S$": {"SGD"}, "HK$": {"HKD"}, "NT$": {"TWD"}, "MX$": {"MXN"}, "R$": {"BRL"},
	"¥": {"JPY", "CNY"}, "￥": {"JPY", "CNY"}, "円": {"JPY"}, "元": {"CNY"}, "CN¥": {"CNY"}, "RMB": {"CNY"},
	"€": {"EUR"}, "£": {"GBP", "EGP", "GIP", "FKP", "SHP"}, "₩": {"KRW"}, "원": {"KRW"},
	"₱": {"PHP"}, "₹": {"INR"}, "Rs": {"INR", "PKR", "LKR", "NPR", "MUR", "SCR"}, "Rs.": {"INR", "PKR", "LKR", "NPR", "MUR", "SCR"},
	"฿": {"THB"}, "₫": {"VND"}, "đ": {"VND"}, "₺": {"TRY"}, "₪": {"ILS"}, "₦": {"NGN"}, "₴": {"UAH"},
	"₸": {"KZT"}, "₡": {"CRC"}, "₲": {"PYG"}, "₵": {"GHS"}, "₭": {"LAK"}, "৳": {"BDT"}, "₮": {"MNT"}, "₽": {"RUB"}, "₼": {"AZN"}, "₾": {"GEL"},
	"Rp": {"IDR"}, "RM": {"MYR"}, "zł": {"PLN"}, "Kč": {"CZK"}, "Ft": {"HUF"}, "lei": {"RON", "MDL"},
	"kr": {"SEK", "NOK", "DKK", "ISK"}, "kr.": {"DKK", "ISK"}, "Fr.": {"CHF"}, "R": {"ZAR"},
	"S/": {"PEN"}, "Bs": {"BOB", "VES"}, "Q": {"GTQ"}, "KSh": {"KES"}, "TSh": {"TZS"}, "USh": {"UGX"},
}

// currency is what a sign or code next to an amount means to a wallet in
// mine, or "" if it isn't one.
func currency(token, mine string) string {
	if cs, ok := symbols[token]; ok {
		if slices.Contains(cs, mine) {
			return mine
		}
		return cs[0]
	}
	if _, ok := wallet.Currencies[token]; ok {
		return token
	}
	return ""
}

// amountRe finds an amount with its currency before or after it: ¥1,280,
// $4.50, US$ 12, 1,280円, 12,50 €, 1 234,56 zł, Rp 50.000, EUR 12.00. A
// sign must touch the number or be one space from it; which matches are
// currencies at all is decided by currency.
var amountRe = func() *regexp.Regexp {
	var signs []string
	for s := range symbols {
		signs = append(signs, regexp.QuoteMeta(s))
	}
	// The longest first, so that "US$" isn't read as "$".
	slices.SortFunc(signs, func(a, b string) int { return len(b) - len(a) })
	sign := `(?:` + strings.Join(signs, "|") + `|\b[A-Z]{3}\b)`
	// Digits, grouped by commas, dots, apostrophes or no-break spaces, with
	// a decimal comma or point.
	number := `\d[\d,.'` + "\u00a0\u202f\u2009" + `]*`
	return regexp.MustCompile(`(` + sign + `)\s?(` + number + `)|(` + number + `)\s?(` + sign + `)`)
}()

// findAmount is the first amount in s in a currency it can tell, for a
// wallet in mine: the number as written, its currency, and the whole match.
func findAmount(s, mine string) (number, cur, found string) {
	if all := amounts(s, mine, 1); len(all) > 0 {
		a := all[0]
		return a.number, a.currency, a.found
	}
	return "", "", ""
}

// amount is one amount found in a text, with where it is (byte offsets of
// the whole match, sign and number).
type amount struct {
	number, currency, found string
	start, end              int
}

// amounts are the amounts in s in a currency it can tell, for a wallet in
// mine, in order: at most max of them (all if max < 0).
func amounts(s, mine string, max int) []amount {
	var out []amount
	for pos := 0; pos < len(s) && (max < 0 || len(out) < max); {
		m := amountRe.FindStringSubmatchIndex(s[pos:])
		if m == nil {
			break
		}
		for i := range m {
			if m[i] >= 0 {
				m[i] += pos
			}
		}
		var token, n string
		if m[2] >= 0 { // the sign first
			token, n = s[m[2]:m[3]], s[m[4]:m[5]]
			pos = m[4] // if it isn't a currency, the number may still have one after it
		} else {
			n, token = s[m[6]:m[7]], s[m[8]:m[9]]
			pos = m[8] // if it isn't a currency, it may be a word before the next number
		}
		// A sign that is letters must be a word of its own: the R of
		// "R150", not of "BAR150" or "150 Rooms".
		if r, _ := utf8.DecodeRuneInString(token); unicode.IsLetter(r) {
			before, _ := utf8.DecodeLastRuneInString(s[:m[0]])
			after, _ := utf8.DecodeRuneInString(s[m[1]:])
			if unicode.IsLetter(before) || unicode.IsLetter(after) {
				continue
			}
		}
		if c := currency(token, mine); c != "" {
			start, end := m[0], m[1]
			for start < end && s[start] == ' ' {
				start++
			}
			for end > start && s[end-1] == ' ' {
				end--
			}
			out = append(out, amount{strings.TrimRight(n, ",.'\u00a0\u202f\u2009"), c, s[start:end], start, end})
			pos = m[1]
		}
	}
	return out
}

// groupedRe is a whole number, its thousands grouped by commas or points
// (1,234,567), or as in India (12,34,567), or not at all.
var groupedRe = regexp.MustCompile(`^(?:\d+|\d{1,3}(?:([,.])\d{3})+|\d{1,2}(?:,\d{2})+,\d{3})$`)

// minorUnits turns an amount as written, "1,280", "4.50", "12,50",
// "1.234,56", "1 234,56" or "1'234.50", into minor units of a currency with
// that many decimal places. The last comma or point is the decimal one
// unless three digits follow it (then it groups thousands), but in a
// currency with three decimal places a point is always decimal.
func minorUnits(s string, exponent int) (int64, bool) {
	s = strings.NewReplacer(" ", "", " ", "", " ", "", "'", "").Replace(s)
	whole, frac := s, ""
	if i := strings.LastIndexAny(s, ",."); i >= 0 {
		after := s[i+1:]
		decimal := len(after) != 3 || (exponent == 3 && s[i] == '.' && strings.Count(s, ".") == 1)
		if decimal {
			whole, frac = s[:i], after
		}
	}
	if !groupedRe.MatchString(whole) || strings.ContainsAny(frac, ",.") {
		return 0, false
	}
	whole = strings.NewReplacer(",", "", ".", "").Replace(whole)
	if len(frac) > exponent {
		if strings.Trim(frac[exponent:], "0") != "" {
			return 0, false // more decimals than the currency has
		}
		frac = frac[:exponent]
	}
	frac += strings.Repeat("0", exponent-len(frac))
	n, err := strconv.ParseInt(whole+frac, 10, 64)
	return n, err == nil
}
