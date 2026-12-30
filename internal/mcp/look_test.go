package mcp

import (
	"os"
	"regexp"
	"slices"
	"strings"
	"testing"
)

// The icons offered to an assistant are exactly those the apps can draw.
func TestIconsAreTheApps(t *testing.T) {
	t.Parallel()
	src, err := os.ReadFile("../../web/src/components/shapes.ts")
	if err != nil {
		t.Fatal(err)
	}
	_, solids, ok := strings.Cut(string(src), "export const solids")
	if !ok {
		t.Fatal("shapes.ts has no solids")
	}
	var have []string
	for _, m := range regexp.MustCompile(`(?m)^  '?(\w+)'?: '`).FindAllStringSubmatch(solids, -1) {
		have = append(have, m[1])
	}
	want := slices.Clone(icons)
	slices.Sort(have)
	slices.Sort(want)
	if !slices.Equal(have, want) {
		t.Errorf("icons %v, the apps draw %v", want, have)
	}
}
