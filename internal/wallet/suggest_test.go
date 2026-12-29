package wallet

import "testing"

func TestSharedName(t *testing.T) {
	t.Parallel()
	for _, c := range []struct {
		a, b string
		want bool
	}{
		{"Amazon", "Amazon.co.jp", true},
		{"ＡＭＡＺＯＮ．ＣＯ．ＪＰ", "AMAZON MARKETPLACE", true},
		{"イオン刈谷店", "イオン 名古屋店", true},
		{"セブン-イレブン 刈谷店", "セブン-イレブン", true},
		{"ファミリーマート", "ファミリーホール", false}, // less than a word
		{"東京ガス", "東京電力", false},         // too little to go by
		{"Star", "Starbucks", false},
		{"Hotel Sunroute", "Hotel Okura", false}, // many shops start with it
		{"株式会社ニトリ", "株式会社サイゼリヤ", false},
		{"", "Amazon", false},
	} {
		for _, p := range [][2]string{{c.a, c.b}, {c.b, c.a}} {
			if got := sharedName(PayeeKey(p[0]), PayeeKey(p[1])) > 0; got != c.want {
				t.Errorf("sharedName(%q, %q) = %v, want %v", p[0], p[1], got, c.want)
			}
		}
	}
}
