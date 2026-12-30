# Play Store listing

What Play Console → Store presence → Main store listing asks for, in the default
language (en-US) and Japanese (ja-JP, under Translations). Images are in
`en-US/` and `ja-JP/` beside this file (`frame.js` draws them; see its top).

Play's limits: app name 30 characters, short description 80, full description
4,000. Keep every claim true to the app: Play removes listings that promise
what the app doesn't do.

## en-US

**App name** (4/30)

```
Save
```

People search the store by what an app does, so a name that says it ("Save: Budget & Expenses", 23/30) is found more often. Play allows that much; it refuses names stuffed with keywords or claims like "best" or "#1".

**Short description** (74/80)

```
Track spending, budgets and every account. Payments can record themselves.
```

**Full description**

```
Save keeps all your money in one place: your bank, cards, e-wallets, investments and cash, what they come to, and what you're saving for.

KNOW WHEN YOU'LL HAVE IT
Say what you're saving for and what it costs. Move what goes in each month and see the date move with it. Payday asks what to put aside, and the month's end says what's left over.

PAYMENTS THAT RECORD THEMSELVES
Pay with Google Wallet and the payment becomes a record by itself, in any currency, from the notification Google Wallet shows. A new shop asks for its category once, with a tap in the notification or on Home; after that it's remembered. In Japan, PayPay and Vpass (SMBC cards) notifications work too.

ADD A RECORD IN SECONDS
Type the amount and tap a category: that's all. Your usual categories come first, and the account you paid with is picked for you. Expenses, income and transfers between your accounts, with notes and tags. No connection? It's kept on your phone and sent when you're back online.

KNOW WHERE IT GOES
Insights shows a week, a month, a year or any dates: what you spent, by category, against your usual, and where the month is heading. Budgets tell you how much a day you can still spend. Recurring payments finds your subscriptions and bills in your records, so you know what's still to come.

IN YOUR CURRENCY
Any of the world's currencies.

ALSO
• Bring your history from Wallet by BudgetBakers (and in Japan, PayPay, MUFG, SMBC Vpass statements and Suica, PASMO and other IC cards)
• Home screen widgets: this month's spending, your budgets, and a quick add
• Light and dark, English and Japanese
• The same wallet on the web at wallet.rudnam.com
• Connect Claude to ask about your spending and tidy your records

PRIVATE BY DESIGN
No ads, and your data is never sold. Notifications from any app other than the ones listed above never leave your phone. You can delete your account and everything in it at any time, from the app or the website.
```

## ja-JP

**アプリ名**

```
Save
```

**簡単な説明** (43/80)

```
支出・予算・すべての口座をひとつに。PayPayやカードの支払いは通知から自動で記録。
```

**詳しい説明**

```
Saveは、銀行口座・クレジットカード・電子マネー・投資・現金をひとつにまとめ、何のために貯めているかまで見える家計簿アプリです。

いつ貯まるかがわかる
貯めたいものと金額を決めて、毎月の額を動かすと、貯まる時期がその場で変わります。給料日には取り分ける額を、月末には残った分をどうするかを選べます。

支払いが自動で記録される
PayPay、三井住友カード（Vpassのご利用通知）、Googleウォレットの通知から、支払いがそのまま記録になります。初めてのお店は、通知かホームから一度タップしてカテゴリを選ぶだけ。次からは覚えています。

数秒で記録
金額を入れてカテゴリをタップするだけ。いつものカテゴリが先頭に並びます。支出・収入・口座間の振替、メモやタグも。電波がなくてもスマホに保存し、つながったときに送ります。

お金の行き先がわかる
週・月・年・好きな期間で、何にいくら使ったか、いつもと比べてどうか、月末にはいくらになりそうかを表示。予算は「1日あといくら使えるか」を教えてくれます。定期支払いは記録からサブスクや請求を見つけ、今月これから出ていく分もわかります。

ほかにも
• PayPay、三菱UFJ銀行、Vpassの明細、Suica・PASMOなどの交通系ICカード、Wallet by BudgetBakersから取り込み
• ホーム画面のウィジェット：今月の支出、予算、すばやく記録
• ライト・ダーク、日本語・英語
• 同じウォレットをウェブでも（wallet.rudnam.com）
• Claudeとつないで、支出について聞いたり記録を整理したり

プライバシー
広告はなく、データを売ることもありません。上記以外のアプリの通知はスマホの外に出ません。アカウントとすべてのデータは、アプリまたはウェブサイトからいつでも削除できます。
```

## Other fields

- **App category**: Finance. **Tags**: Budget, Expense tracker, Personal finance.
- **Contact details**: an email address (shown to everyone; see "Going to production, worldwide" in `../README.md`) and the website `https://wallet.rudnam.com`.
- **App icon**: `../store_icon.png` (512×512, from `./icons.sh`).
- **Feature graphic**: `en-US/feature-graphic.png`, `ja-JP/feature-graphic.png` (1024×500).
- **Phone screenshots**: `en-US/phone-1.png` … `phone-5.png`, likewise `ja-JP/` (1080×1920, 9:16), in that order.
