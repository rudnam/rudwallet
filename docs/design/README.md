# Design direction

How Wallet looks and moves. The images are the website at phone width with
the demo's data, light and dark (`<screen>-dark.png`): `home`, `activity`,
`insights`, `settings`, `account` (opened from its card) and `add`. Colours,
sizes and the easing curve are tokens at the top of `web/src/styles.css`.

## Look

- **Open pages.** Lists and sections sit on the page itself, parted by
  hairlines and space. No boxes round everything; the one panel is Activity's
  "to check", because it's the one thing that asks for something.
- **Hanken Grotesk** for text and figures, with digits of equal width.
  Japanese uses the device's own font, so no Japanese font ships.
- **One accent, blue**, for what you press and how far along you are (the
  plus, Save, budget bars, the chart). **Orange** only for something that
  needs a look. Red for over budget and deleting, green for money in.
- **Accounts are a pile of cards** in their own colours, each showing its
  name and balance. Tap one to open its account, hold it to move it. Beside a
  record, its account is the same card, tiny.
- **A record leads with its category**: a white icon on a solid circle of
  the category's colour. A payment waiting for one has an orange outlined
  question mark.
- **Few words.** A figure and its label, not a sentence about it.
- **Dark and light**, both flat. Appearance follows the device unless changed
  in Settings.
- **Wide screens use their width**: what stands still on the left, the long
  list on the right.

## What goes where

- **Four tabs**: Home, Activity, Insights, Settings, and the plus.
- **Home** is the total, the cards, how the month stands, the next two
  payments and the latest records.
- **Payments to check** are at the top of Activity, only when there are any.
  Each offers its likely category: one tap files it, and Undo takes it back.
- **Budgets** are a section of Insights, changed there too.
- **Insights compares with usual**: the average of up to three periods
  before, up to the same day. Each category says what it usually comes to.
- **The app never asks on a schedule.** It shows the state and offers the
  action (Cash has a Count cash button, with no weekly prompt).

## Motion

Movement says what just changed, and nothing moves for its own sake.

- A card opens into its account and goes back into the pile, its balance
  travelling with it.
- An amount rolls, and a bar fills, from what it last was to what it is now.
  Unchanged, they stay still.
- A payment dealt with slides away; the list opens where the record goes.
- The marks for the chosen tab and page slide to the new one.
- Pages change in under a quarter of a second, cards in a third. One easing
  curve, fast then settling, no bounce.
- With "reduce motion" on, nothing moves.
