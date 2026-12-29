# Design direction

How Save looks and moves. The images are the website at phone width with
the demo's data, light and dark (`<screen>-dark.png`): `home`, `activity`,
`insights`, `goals`, `settings`, `account` and `add`. Colours, sizes and the
easing curve are tokens at the top of `web/src/styles.css`; the Android app has
the same ones in `core/designsystem`.

## Look

- **White groups on a warm, pale ground**; near-black ones on black in the
  dark. Rows in a group are parted by a hairline that starts where their text
  does. No borders round groups, no gradients, no shadows to speak of.
- **Figtree** for text and figures. Headings and amounts are heavy, everything
  else regular; the size and weight say what matters, not a colour. Japanese
  uses the device's own font, so no Japanese font ships.
- **Black is for pressing**: the plus, Save, the chosen tab (white in the dark).
- **A colour means one thing.** Orange is spending, purple is goals, green is
  what grew or came in. Red is over budget and deleting. The rest of the colour
  is the user's own: categories and accounts, in the colours they chose.
- **A record leads with its category**: a white icon on a solid circle of the
  category's colour. An account is a small card of its own colour.
- **Few words.** A figure and its label, not a sentence about it.
- **Dark and light** follow the device unless changed in Settings.
- **Wide screens use their width**: the bar becomes a sidebar, and pages with
  enough on them take two columns.

## What goes where

- **Four tabs**, Home, Activity, Insights and Goals, with the plus in the
  middle. Search and Settings are at the top of Home (Settings is in the
  sidebar on a wide screen).
- **Home** is what everything comes to and how it got there, the month, the
  next goal, the accounts, what's coming up and the latest records.
- **Payments to check** are at the top of Activity, only when there are any.
  Each offers its likely category: one tap files it, and Undo takes it back.
- **Insights** is one period at a time, beside the ones before it; budgets, and
  what comes back every month (subscriptions, bills, income), are there too.
- **Goals** is the years ahead on one line: what there is, going by what's
  saved each month, with each goal where it's reached.
- **The app never asks on a schedule.** It shows the state and offers the
  action (Cash has a Count cash button, with no weekly prompt).

## Motion

Movement says what just changed, and nothing moves for its own sake.

- An account opens from its row, its mark and balance travelling with it.
- An amount rolls, and a bar fills, from what it last was to what it is now.
  Unchanged, they stay still.
- A chart moves to its new range rather than starting again, and pointing at it
  shows that day's figure in place of today's.
- A payment dealt with slides away; the list opens where the record goes.
- The pill behind a chosen period slides to the new one.
- Pages change in under a quarter of a second. One easing curve, fast then
  settling, no bounce, and nothing on the page jumps when data arrives.
- With "reduce motion" on, nothing moves.
