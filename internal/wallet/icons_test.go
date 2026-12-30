package wallet

import (
	"os"
	"regexp"
	"strings"
	"testing"
)

// Every default's icon is a glyph both apps can draw: the web's glyphs
// (web/src/components/shapes.ts) and Android's (Shapes.kt), both written by
// scripts/icons.mjs. An icon either one lacks shows as the category's initial.
func TestDefaultIconsAreGlyphs(t *testing.T) {
	t.Parallel()
	sources := map[string]*regexp.Regexp{
		"../../web/src/components/shapes.ts": regexp.MustCompile(`(?m)^  '?(\w+)'?: '`),
		"../../android/core/designsystem/src/main/kotlin/com/rudnam/wallet/core/designsystem/icon/Shapes.kt": regexp.MustCompile(`(?m)^        "(\w+)" to `),
	}
	for path, re := range sources {
		src, err := os.ReadFile(path)
		if err != nil {
			t.Fatal(err)
		}
		// After the app's own icons, on the web, come the ones a category can wear.
		_, glyphs, ok := strings.Cut(string(src), "export const solids")
		if !ok {
			glyphs = string(src)
		}
		have := map[string]bool{}
		for _, m := range re.FindAllStringSubmatch(glyphs, -1) {
			have[m[1]] = true
		}
		for _, c := range defaultCategories {
			if !have[c.Icon] {
				t.Errorf("%s: no glyph %q for %q", path, c.Icon, c.Name)
			}
		}
	}
}
