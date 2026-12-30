package mcp

import "regexp"

// icons are the ones a category or goal can wear, by the key both apps know
// them by (web/src/components/shapes.ts, Shapes.kt).
var icons = []string{
	"food", "grocery", "store", "shopping", "transit", "home", "bills", "health", "fun", "travel", "other", "salary",
	"money", "coffee", "gift", "school", "phone", "car", "sport", "beauty", "card", "bank", "savings", "kids",
	"pet", "clothes", "clean", "repeat", "shield", "tag", "laptop", "delivery", "dining", "sofa", "key", "building",
	"wrench", "bolt", "water", "route", "taxi", "medical", "pill", "palette", "ticket", "play", "luggage", "bed",
	"camera", "family", "care", "cap", "pencil", "exam", "envelope", "donate", "percent", "umbrella", "growth", "globe",
	"swap", "lend", "borrow", "return", "split", "medal", "receipt", "pie",
}

var (
	iconArg  = map[string]any{"type": "string", "enum": icons}
	colorArg = map[string]any{"type": "string", "pattern": colorForm.String(), "description": "Such as #c2410c. The app draws a pale tile of it, so not a pale colour."}

	colorForm = regexp.MustCompile("^#[0-9a-fA-F]{6}$")
)

// look is what a category looks like in a tool's arguments; absent ones are
// left alone.
type look struct {
	Icon  *string `json:"icon"`
	Color *string `json:"color"`
}

func (l look) on(icon, color *string) error {
	if l.Icon != nil {
		if err := checkIcon(*l.Icon); err != nil {
			return err
		}
		*icon = *l.Icon
	}
	if l.Color != nil {
		if !colorForm.MatchString(*l.Color) {
			return toolErrorf("color must be like #c2410c")
		}
		*color = *l.Color
	}
	return nil
}

func checkIcon(key string) error {
	for _, k := range icons {
		if k == key {
			return nil
		}
	}
	return toolErrorf("no such icon")
}
