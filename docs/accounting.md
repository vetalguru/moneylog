# How the books work

moneylog keeps double-entry books and shows them as plain spending and
income. Every operation is a set of lines that add up to zero, so money
cannot appear or vanish.

## Two books

- **My book**: my cards, my cash, my spending. Nobody else sees it.
- **The family book**: the common card, the cash envelopes, family
  spending, and what each person and the family owe each other.

A person whose own book is not in the program (they do not have to keep
one) still appears in the family book: who paid, what is owed to them, and
their share of the income.

An operation that touches both books is stored as two halves with one id.
They are saved, changed, deleted and synced together.

## Accounts

| Name | What |
|---|---|
| `a:<id>` | a card, a cash envelope, a deposit, bonds, bitcoin |
| `c:<id>` | a category of spending or income |
| `s:back:<person>` | the family owes the person for purchases |
| `s:pledge:<person>` | the person has not yet passed on their share of an income |
| `s:borrow:<person>` | the person spent common money on themselves |
| `s:given:<person>` | what the person has put into the family in all |
| `s:opening` | the other side of an account's first balance |

The accounts named after a person stand in both books with opposite signs.

**Debts are never set off.** If I promised 5000 and the family owes me
2000, that is two records and two transfers, so the history shows what
each one was.

## Rules

1. A family purchase from my card is the family's spending at once, on the
   day of the purchase, and the family owes me that sum. My card has less
   from that moment. The purchase stands in my list too, marked that the
   family gives the money back, but it is no spending of mine. What the
   family gives back goes to the oldest purchases first.
2. A compensation closes that debt. It is not income.
3. A set share of any income (a per cent, in the settings; it may be zero)
   is promised to the family the moment the income is recorded. It waits
   until the transfer is recorded, separately for each income. Not all that
   comes in is earned, so an income can be recorded with no share; it can not
   lose one that was passed on already.
4. A family does not pay, someone of it does. So a common account is not
   offered for a purchase, a loan's payment or a goal; its money moves
   between the common accounts or goes to the one who paid. Two things stay:
   purchases recorded from a common account before (my own from it is my
   spending, and I owe the sum back), and what a bank says went from it.
5. A refund for a family purchase first lowers what the family owes me.
   What is above that I owe to the family. Money back for any purchase is a
   refund and no income: it lowers the spending of its category, and nothing
   of it is promised.
6. The family gives back no more than it owes. When more comes to my card, the
   rest is still common money in my hands, and I owe it: I return it, pass it
   on to another common account, or spend it on the family. What I owe and
   what the family owes me stand side by side; they are set off against each
   other only when I ask, and that is an operation of its own. Of my transfer
   to the family the share of an income is closed first, or what I hold when
   no share is open or the sum is just that; only what is beyond both is a gift.
7. Debts are in hryvnias, at the value on the day. Later changes of the
   rate do not touch them.
8. Moving money between accounts of one book is a transfer, never spending.
9. Balances are never stored. They are counted from the operations, so two
   devices cannot disagree about them.

   What the person says is on an account is kept with its time. It stays true
   whatever is recorded later of the time before it, by a bank or by hand:
   the opening balance, or the correction it made, is counted again. For the
   day itself the bank's time decides; a purchase typed by hand counts as made
   after it.

10. Money that someone hands me, of the family or not, is no income: the account
    has more, and nothing is shared, owed or paid back by it. A debt of
    the family is closed only by a transfer from the common money.
11. A loan is an account below zero. A payment of it is two records: the
    interest, which is spending, and the rest, a transfer that makes the debt
    smaller. If I or someone else pays a family loan, the family owes us both.
12. Money put aside for a purchase does not move. It is a mark that less of
    what is on the accounts is free, and it is gone when the purchase is
    recorded.

## Calculators

They only count; nothing they show is recorded.

- **Yearly rate**: the one compounded rate at which all that goes away equals
  all that comes, by days of a 365-day year. It is the equation of the annual
  percentage rate in the EU's consumer credit rules, on which the National
  Bank's method for the real rate of a loan is based.
- **A loan** is counted by months, a twelfth of the yearly rate each. The real
  rate takes in the fee at once, the monthly one and the insurance.
- **A deposit** brings interest from the day after the money comes to the day
  before it is given back (Civil Code, article 1061), by days of a 365-day
  year. Tax is 18% and the military levy 5%, kept by the bank; the field can
  be changed when the law does.
- **Government bonds** are free of both, their coupons come every 182 days (or
  91, 364), and a coupon is the yearly rate divided by the number of coupons in
  a year. Others pay by months, and their coupons and discount are taxed.

## Amounts

Whole numbers of the smallest unit (kopecks, cents, satoshi). Each line has
the amount in the account's currency and its value in kopecks on that day.
The values of an operation add up to zero.

The twenty worked examples are tests:
`lib/core/src/test/kotlin/org/vetalguru/moneylog/core/FamilyCasesTest.kt`.
