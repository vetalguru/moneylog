package records

import (
	"encoding/json"
	"math/rand/v2"
	"strings"
	"testing"
	"time"
)

var now = time.Date(2026, 12, 25, 8, 0, 0, 0, time.UTC)

const buy = `{"type":"expense","date":"2026-12-25","party":"Shop","lines":[` +
	`{"acc":"a:card","amount":-100,"currency":"UAH","value":-100},{"acc":"c:food","amount":100,"currency":"UAH","value":100}]}`

func rec(kind, body string) Record {
	return Record{Book: "b1", Kind: kind, ID: "r1", Body: json.RawMessage(body), UpdatedAt: now.UnixMilli(), DeviceID: "phone"}
}

func with(f func(*Record)) Record {
	r := rec(KindTx, buy)
	f(&r)
	return r
}

const rent = `{"first":"2027-01-31","every":"month","mode":"expense","amount":45000,"source":"card","category":"home","whose":"mine"}`

func TestValidRecords(t *testing.T) {
	for _, r := range []Record{
		rec(KindTx, buy),
		with(func(r *Record) { r.Deleted = true }),
		with(func(r *Record) { r.UpdatedAt += day }),
		rec(KindTx, `{"type":"transfer","date":"2024-02-29","pair":"b2","settles":"x","payer":"p","note":"n","lines":[`+
			`{"acc":"a:usd","amount":10000,"currency":"USD","value":440500},{"acc":"a:card","amount":-440500,"currency":"UAH","value":-440500}]}`),
		rec(KindTx, `{"type":"expense","date":"2026-12-25","lines":[`+
			`{"acc":"a:btc","amount":-1,"currency":"BTC","value":0},{"acc":"a:btc2","amount":1,"currency":"BTC","value":0}]}`),
		rec(KindAccount, `{"name":"Моя карта","type":"card","currency":"UAH","order":1,"closed":false}`),
		rec(KindCategory, `{"name":"Продукты","side":"expense","parent":"c0","icon":"cart","order":0,"hidden":false}`),
		rec(KindPerson, `{"name":"Партнёр"}`),
		rec(KindSetting, `{"value":"40"}`),
		rec(KindBank, `{"account":"my-card","at":1798000000000,"amount":-45000,"description":"Shop"}`),
		rec(KindBank, `{"account":"my-card","at":1798000000000,"amount":-45000,"description":"","mcc":5411,"hold":true,"tx":"t1"}`),
		rec(KindAccount, `{"name":"Loan","type":"loan","currency":"UAH"}`),
		rec(KindGoal, `{"name":"Bike","price":2500000,"currency":"UAH"}`),
		rec(KindGoal, `{"name":"Bike","price":60000,"currency":"USD","by":"2027-06-01","monthly":10000,"order":2,"link":"shop.example","bought":"t1"}`),
		rec(KindSaving, `{"goal":"g1","date":"2027-01-15","amount":-5000}`),
		rec(KindLoan, `{"percent":"12.5","kind":"annuity","next":"2027-01-31","months":12,"total":10000000}`),
		rec(KindLoan, `{"percent":"0","kind":"equal_parts","next":"2027-01-31","payment":50000}`),
		rec(KindPicture, `{"jpeg":"/9j/4AA="}`),
		rec(KindPicture, `{"jpeg":""}`),
	} {
		if err := Validate(r, now); err != nil {
			t.Errorf("%s %s: %v", r.Kind, r.Body, err)
		}
	}
}

func TestInvalidRecords(t *testing.T) {
	line := func(a, b string) string {
		return `{"type":"expense","date":"2026-12-25","lines":[` + a + `,` + b + `]}`
	}
	const card, food = `{"acc":"a:card","amount":-100,"currency":"UAH","value":-100}`, `{"acc":"c:food","amount":100,"currency":"UAH","value":100}`
	cases := []struct {
		name string
		r    Record
		want string
	}{
		{"book", with(func(r *Record) { r.Book = "" }), "book: is not an id"},
		{"id", with(func(r *Record) { r.ID = "a/b" }), "id: is not an id"},
		{"device", with(func(r *Record) { r.DeviceID = "" }), "device_id: must be 1 to 64 characters"},
		{"old", with(func(r *Record) { r.UpdatedAt = 1 }), "updated_at: must be between 2000-01-01 and 24 hours from now"},
		{"ahead", with(func(r *Record) { r.UpdatedAt += day + 1 }), "updated_at: must be between 2000-01-01 and 24 hours from now"},
		{"goal price", rec(KindGoal, `{"name":"Bike","price":0,"currency":"UAH"}`), "body.price: is out of range"},
		{"goal currency", rec(KindGoal, `{"name":"Bike","price":1,"currency":"XXX"}`), "body.currency: is not a currency"},
		{"goal day", rec(KindGoal, `{"name":"Bike","price":1,"currency":"UAH","by":"soon"}`), "body.by: is not a date"},
		{"goal link", rec(KindGoal, `{"name":"Bike","price":1,"currency":"UAH","link":"`+strings.Repeat("a", 501)+`"}`), "body.link: is too long"},
		{"saving", rec(KindSaving, `{"goal":"g1","date":"2027-01-15","amount":0}`), "body.amount: is out of range"},
		{"loan rate", rec(KindLoan, `{"percent":"-1","kind":"annuity","next":"2027-01-31","months":12}`), "body.percent: is not a rate"},
		{"loan term", rec(KindLoan, `{"percent":"1","kind":"annuity","next":"2027-01-31"}`), "body.months: either months or payment"},
		{"goal name", rec(KindGoal, `{"name":"","price":1,"currency":"UAH"}`), "body.name: must be 1 to 64 characters, without spaces at the ends"},
		{"goal month", rec(KindGoal, `{"name":"Bike","price":1,"currency":"UAH","monthly":-1}`), "body.monthly: is out of range"},
		{"goal bought", rec(KindGoal, `{"name":"Bike","price":1,"currency":"UAH","bought":"no id"}`), "body.bought: is not an id"},
		{"saving goal", rec(KindSaving, `{"goal":"","date":"2027-01-15","amount":1}`), "body.goal: is not an id"},
		{"saving day", rec(KindSaving, `{"goal":"g1","date":"soon","amount":1}`), "body.date: is not a date"},
		{"loan kind", rec(KindLoan, `{"percent":"1","kind":"x","next":"2027-01-31","months":1}`), "body.kind: must be annuity or equal_parts"},
		{"loan day", rec(KindLoan, `{"percent":"1","kind":"annuity","next":"soon","months":1}`), "body.next: is not a date"},
		{"loan payment", rec(KindLoan, `{"percent":"1","kind":"annuity","next":"2027-01-31","payment":-1}`), "body.payment: is out of range"},
		{"loan total", rec(KindLoan, `{"percent":"1","kind":"annuity","next":"2027-01-31","months":1,"total":-1}`), "body.total: is out of range"},
		{"loan long", rec(KindLoan, `{"percent":"1","kind":"annuity","next":"2027-01-31","months":601}`), "body.months: is out of range"},
		{"picture", rec(KindPicture, `{"jpeg":"PHN2Zz4="}`), "body.jpeg: is not a JPEG in Base64"},
		{"large picture", rec(KindPicture, `{"jpeg":"`+strings.Repeat("A", 200_001)+`"}`), "body.jpeg: is too large"},
		{"kind", rec("plan", `{}`), "kind: is not known to this server: it may need an upgrade"},
		{"no body", rec(KindTx, ``), "body: must be a JSON object"},
		{"array", rec(KindTx, `[]`), "body: must be a JSON object"},
		{"broken", rec(KindTx, `{"type":`), "body: unexpected EOF"},
		{"two objects", rec(KindPerson, `{"name":"A"}{}`), "body: must be one JSON object"},
		{"unknown key", rec(KindPerson, `{"name":"A","age":3}`), `body: unknown field "age"`},
		{"wrong type", rec(KindPerson, `{"name":3}`), "body: name has the wrong type"},
		{"a fraction", rec(KindTx, strings.Replace(buy, "-100,", "-100.5,", 1)), "body: amount has the wrong type"},
		{"type", rec(KindTx, strings.Replace(buy, "expense", "theft", 1)), "body.type: is not a type of operation"},
		{"date", rec(KindTx, strings.Replace(buy, "2026-12-25", "2026-02-30", 1)), "body.date: is not a date"},
		{"party", rec(KindTx, strings.Replace(buy, "Shop", strings.Repeat("я", 201), 1)), "body.party: is too long"},
		{"note", rec(KindTx, strings.Replace(buy, `"party":"Shop"`, `"note":"`+strings.Repeat("я", 2001)+`"`, 1)), "body.note: is too long"},
		{"payer", rec(KindTx, strings.Replace(buy, `"party":"Shop"`, `"payer":"?"`, 1)), "body.payer: is not an id"},
		{"own pair", rec(KindTx, strings.Replace(buy, `"party":"Shop"`, `"pair":"b1"`, 1)), "body.pair: is not another book"},
		{"settles", rec(KindTx, strings.Replace(buy, `"party":"Shop"`, `"settles":" "`, 1)), "body.settles: is not an id"},
		{"one line", rec(KindTx, `{"type":"expense","date":"2026-12-25","lines":[`+card+`]}`), "body.lines: must have 2 to 200 items"},
		{"unbalanced", rec(KindTx, line(card, strings.ReplaceAll(food, "100", "99"))), "body.lines: do not add up to zero"},
		{"acc", rec(KindTx, line(card, strings.Replace(food, "c:food", "food", 1))), "body.lines[1].acc: is not an account"},
		{"currency", rec(KindTx, line(card, strings.Replace(food, "UAH", "RUB", 1))), "body.lines[1].currency: is not a currency"},
		{"zero", rec(KindTx, line(`{"acc":"a:card","amount":0,"currency":"UAH","value":0}`, food)), "body.lines[0].amount: is out of range"},
		{"huge", rec(KindTx, line(card, strings.ReplaceAll(food, "100", "1000000000000001"))), "body.lines[1].amount: is out of range"},
		{"sign", rec(KindTx, line(`{"acc":"a:usd","amount":-100,"currency":"USD","value":100}`, food)), "body.lines[0].value: is out of range"},
		{"value", rec(KindTx, line(`{"acc":"a:card","amount":-100,"currency":"UAH","value":-99}`, food)), "body.lines[0].value: differs from the amount"},
		{"foreign category", rec(KindTx, line(card, `{"acc":"c:food","amount":2,"currency":"USD","value":100}`)), "body.lines[1].currency: only an account holds a foreign currency"},
		{"account name", rec(KindAccount, `{"name":" A","type":"card","currency":"UAH"}`), "body.name: must be 1 to 64 characters, without spaces at the ends"},
		{"account type", rec(KindAccount, `{"name":"A","type":"house","currency":"UAH"}`), "body.type: is not a type of account"},
		{"account currency", rec(KindAccount, `{"name":"A","type":"card","currency":"uah"}`), "body.currency: is not a currency"},
		{"account order", rec(KindAccount, `{"name":"A","type":"card","currency":"UAH","order":-1}`), "body.order: is out of range"},
		{"category name", rec(KindCategory, `{"name":"","side":"expense"}`), "body.name: must be 1 to 64 characters, without spaces at the ends"},
		{"category side", rec(KindCategory, `{"name":"A","side":"both"}`), "body.side: must be expense or income"},
		{"own parent", rec(KindCategory, `{"name":"A","side":"expense","parent":"r1"}`), "body.parent: is not another category"},
		{"icon", rec(KindCategory, `{"name":"A","side":"expense","icon":"<svg>"}`), "body.icon: is not an icon name"},
		{"person", rec(KindPerson, `{"name":"`+strings.Repeat("я", 65)+`"}`), "body.name: must be 1 to 64 characters, without spaces at the ends"},
		{"bank account", rec(KindBank, `{"account":"","at":1798000000000,"amount":-1}`), "body.account: is not an id"},
		{"bank time", rec(KindBank, `{"account":"a","at":1798000000,"amount":-1}`), "body.at: is before 2000-01-01"},
		{"bank amount", rec(KindBank, `{"account":"a","at":1798000000000,"amount":0}`), "body.amount: is out of range"},
		{"bank words", rec(KindBank, `{"account":"a","at":1798000000000,"amount":1,"description":"`+strings.Repeat("я", 2001)+`"}`), "body.description: is too long"},
		{"bank mcc", rec(KindBank, `{"account":"a","at":1798000000000,"amount":1,"mcc":10000}`), "body.mcc: is not a merchant category code"},
		{"bank tx", rec(KindBank, `{"account":"a","at":1798000000000,"amount":1,"tx":"?"}`), "body.tx: is not an id"},
		{"bank skip", rec(KindBank, `{"account":"a","at":1798000000000,"amount":1,"tx":"t","skip":true}`), "body.skip: it is recorded already"},
		{"planned first", rec(KindPlanned, strings.Replace(rent, `"2027-01-31"`, `"soon"`, 1)), "body.first: is not a date"},
		{"planned every", rec(KindPlanned, strings.Replace(rent, `"month"`, `"day"`, 1)), "body.every: is not known to this server: it may need an upgrade"},
		{"planned done", rec(KindPlanned, strings.Replace(rent, `"mode"`, `"done":"x","mode"`, 1)), "body.done: is not a date"},
		{"planned last", rec(KindPlanned, strings.Replace(rent, `"mode"`, `"last":"2027-13-01","mode"`, 1)), "body.last: is not a date"},
		{"planned mode", rec(KindPlanned, strings.Replace(rent, `"expense"`, `"gift"`, 1)), "body.mode: must be expense, income or transfer"},
		{"planned amount", rec(KindPlanned, strings.Replace(rent, `45000`, `0`, 1)), "body.amount: is out of range"},
		{"planned own", rec(KindPlanned, strings.Replace(rent, `45000`, `45000,"own":45000`, 1)), "body.own: is out of range"},
		{"planned whose", rec(KindPlanned, strings.Replace(rent, `"mine"`, `"ours"`, 1)), "body.whose: must be mine, shared or split"},
		{"planned category", rec(KindPlanned, strings.Replace(rent, `"home"`, `"?"`, 1)), "body.category: is not an id"},
		{"planned party", rec(KindPlanned, strings.Replace(rent, `"mode"`, `"party":"`+strings.Repeat("я", 201)+`","mode"`, 1)), "body.party: is too long"},
		{"planned note", rec(KindPlanned, strings.Replace(rent, `"mode"`, `"note":"`+strings.Repeat("я", 2001)+`","mode"`, 1)), "body.note: is too long"},
		{"setting", rec(KindSetting, `{"value":"`+strings.Repeat("я", 2001)+`"}`), "body.value: is too long"},
	}
	for _, c := range cases {
		err := Validate(c.r, now)
		if err == nil || err.Error() != c.want {
			t.Errorf("%s: got %v, want %s", c.name, err, c.want)
		}
	}
}

func half(pair, acc string, claim int64) Tx {
	return Tx{Type: "expense", Date: "2026-12-25", Pair: pair, Lines: []Line{
		{Acc: "a:x", Amount: -claim, Currency: base, Value: -claim}, {Acc: acc, Amount: claim, Currency: base, Value: claim},
	}}
}

func TestCheckPair(t *testing.T) {
	mine, family := half("fam", "s:back:me", 860), half("mine", "s:back:me", -860)
	if err := CheckPair("mine", mine, "fam", family); err != nil {
		t.Fatalf("a good pair: %v", err)
	}
	change := func(f func(*Tx)) Tx { b := half("mine", "s:back:me", -860); f(&b); return b }
	for _, c := range []struct {
		b    Tx
		want string
	}{
		{change(func(b *Tx) { b.Pair = "" }), "pair: the other half names another book"},
		{change(func(b *Tx) { b.Type = "refund" }), "type: differs from the other half"},
		{change(func(b *Tx) { b.Date = "2026-12-24" }), "date: differs from the other half"},
		{half("mine", "s:back:me", -859), "lines: do not agree with the other half"},
		{half("mine", "s:borrow:me", -860), "lines: do not agree with the other half"},
	} {
		if err := CheckPair("mine", mine, "fam", c.b); err == nil || err.Error() != c.want {
			t.Errorf("got %v, want %s", err, c.want)
		}
	}
}

// A sum of accepted lines cannot overflow: random balanced operations pass,
// and one kopeck off fails.
func TestBalanceProperty(t *testing.T) {
	rnd := rand.New(rand.NewPCG(1, 2))
	for range 500 {
		var x Tx
		x.Type, x.Date = "expense", "2026-01-01"
		var sum int64
		for i := 0; i < 1+rnd.IntN(50); i++ {
			v := 1 + rnd.Int64N(maxAmount/100)
			sum += v
			x.Lines = append(x.Lines, Line{Acc: "c:x", Amount: v, Currency: base, Value: v})
		}
		x.Lines = append(x.Lines, Line{Acc: "a:x", Amount: -sum, Currency: base, Value: -sum})
		if err := checkTx("b", x); err != nil {
			t.Fatal(err)
		}
		x.Lines[0].Amount++
		x.Lines[0].Value++
		if err := checkTx("b", x); err == nil {
			t.Fatal("one kopeck off was accepted")
		}
	}
}
