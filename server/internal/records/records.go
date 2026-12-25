// Package records holds the record model and the rules every record must
// meet. The app checks the same rules (lib/core, TxCheck); the server checks
// them again, because a client's word is not enough.
package records

import (
	"bytes"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"regexp"
	"strings"
	"time"
	"unicode/utf8"
)

// Record is one thing kept in a book: an operation, an account, a category.
// Its id is unique inside the book and kind, so the two halves of an
// operation that touches both books share one id. UpdatedAt is milliseconds
// since the Unix epoch.
type Record struct {
	Book      string          `json:"book"`
	Kind      string          `json:"kind"`
	ID        string          `json:"id"`
	Body      json.RawMessage `json:"body"`
	UpdatedAt int64           `json:"updated_at"`
	DeviceID  string          `json:"device_id"`
	Deleted   bool            `json:"deleted"`
}

// Tx is the body of an operation: one half of it, in one book. The lines'
// values add up to zero.
type Tx struct {
	Type    string `json:"type"`
	Date    string `json:"date"`
	Party   string `json:"party,omitempty"`
	Note    string `json:"note,omitempty"`
	Payer   string `json:"payer,omitempty"`
	Pair    string `json:"pair,omitempty"`
	Settles string `json:"settles,omitempty"`
	Lines   []Line `json:"lines"`
}

// Line is one line of an operation: Amount in the smallest unit of Currency,
// Value in kopecks.
type Line struct {
	Acc      string `json:"acc"`
	Amount   int64  `json:"amount"`
	Currency string `json:"currency"`
	Value    int64  `json:"value"`
}

// Account is the body of an account.
type Account struct {
	Name     string `json:"name"`
	Type     string `json:"type"`
	Currency string `json:"currency"`
	Order    int    `json:"order"`
	Closed   bool   `json:"closed"`
}

// Category is the body of a category. Parent is another category of the
// same book and side.
type Category struct {
	Name   string `json:"name"`
	Side   string `json:"side"`
	Parent string `json:"parent,omitempty"`
	Icon   string `json:"icon,omitempty"`
	Order  int    `json:"order"`
	Hidden bool   `json:"hidden"`
}

// Person is the body of a person of the family book. Its id is the id of
// the person's own book, whether that book is here or not.
type Person struct {
	Name string `json:"name"`
}

// Setting is the body of a setting; its id is the setting's name.
type Setting struct {
	Value string `json:"value"`
}

// Bank is the body of a line of a bank's statement, in the book of the
// account it belongs to. Its id is made of the bank's own id of the line,
// so the same statement fetched on two devices gives the same records.
// Tx is the operation it was recorded as; Skip says that it needs none.
type Bank struct {
	Account     string `json:"account"`
	At          int64  `json:"at"`
	Amount      int64  `json:"amount"`
	Description string `json:"description"`
	MCC         int    `json:"mcc,omitempty"`
	Hold        bool   `json:"hold,omitempty"`
	Tx          string `json:"tx,omitempty"`
	Skip        bool   `json:"skip,omitempty"`
}

// Planned is the body of a planned payment, in the book of the person who
// keeps the accounts: an operation to come, once or again and again. Done is
// the last day that was dealt with and needs no operation; nothing comes
// after Last.
type Planned struct {
	First    string `json:"first"`
	Every    string `json:"every"`
	Done     string `json:"done,omitempty"`
	Last     string `json:"last,omitempty"`
	Remind   int    `json:"remind,omitempty"`
	Mode     string `json:"mode"`
	Amount   int64  `json:"amount"`
	Own      int64  `json:"own,omitempty"`
	Source   string `json:"source,omitempty"`
	Person   string `json:"person,omitempty"`
	Target   string `json:"target,omitempty"`
	Category string `json:"category,omitempty"`
	Whose    string `json:"whose,omitempty"`
	Party    string `json:"party,omitempty"`
	Note     string `json:"note,omitempty"`
}

// Goal is a purchase to save for.
type Goal struct {
	Name     string `json:"name"`
	Price    int64  `json:"price"`
	Currency string `json:"currency"`
	By       string `json:"by,omitempty"`
	Monthly  int64  `json:"monthly,omitempty"`
	Order    int    `json:"order,omitempty"`
	Link     string `json:"link,omitempty"`
	Bought   string `json:"bought,omitempty"`
}

// Saving is money put aside for a goal, or taken back when below zero.
type Saving struct {
	Goal   string `json:"goal"`
	Date   string `json:"date"`
	Amount int64  `json:"amount"`
}

// Loan is how the debt on the account of the same id is paid back.
type Loan struct {
	Percent string `json:"percent"`
	Kind    string `json:"kind"`
	Next    string `json:"next"`
	Months  int    `json:"months,omitempty"`
	Payment int64  `json:"payment,omitempty"`
	Total   int64  `json:"total,omitempty"`
}

// Picture is a small picture of the goal or the loan of the same id.
type Picture struct {
	JPEG string `json:"jpeg"`
}

// Kinds of records.
const (
	KindTx       = "tx"
	KindAccount  = "account"
	KindCategory = "category"
	KindPerson   = "person"
	KindSetting  = "setting"
	KindBank     = "bank"
	KindPlanned  = "planned"
	KindGoal     = "goal"
	KindSaving   = "saving"
	KindLoan     = "loan"
	KindPicture  = "picture"
)

// Kinds of books.
const (
	BookPersonal = "personal"
	BookFamily   = "family"
)

// FieldError names the field that is wrong, as a JSON path.
type FieldError struct {
	Field   string
	Message string
}

func (e *FieldError) Error() string { return e.Field + ": " + e.Message }

// Prefix returns the error with path put in front of the field.
func (e *FieldError) Prefix(path string) *FieldError {
	if e.Field == "" {
		return &FieldError{Field: path, Message: e.Message}
	}
	return &FieldError{Field: path + "." + e.Field, Message: e.Message}
}

const (
	minTime    = int64(946684800000) // 2000-01-01T00:00:00Z
	day        = int64(24 * 3600 * 1000)
	maxAmount  = int64(1_000_000_000_000_000)
	maxLines   = 200
	maxParty   = 200
	maxNote    = 2000
	maxName    = 64
	maxSetting = 2000
	maxOrder   = 1_000_000
	maxMCC     = 9999
	base       = "UAH"
	maxRemind  = 31
	maxLink    = 500
	maxMonths  = 600
	maxPicture = 200_000
)

var (
	idRe      = regexp.MustCompile(`^[A-Za-z0-9_-]{1,64}$`)
	percentRe = regexp.MustCompile(`^\d{1,4}(\.\d{1,6})?$`)
	accRe     = regexp.MustCompile(`^((a|c):[A-Za-z0-9_-]{1,64}|s:(back|pledge|borrow|given):[A-Za-z0-9_-]{1,64}|s:opening)$`)
)

func fail(field, msg string) *FieldError { return &FieldError{Field: field, Message: msg} }

// currencies an account can hold: money and coins.
var currencies = []string{base, "USD", "EUR", "BTC", "ETH", "USDT", "USDC", "BNB", "SOL", "XRP", "TON"}

func oneOf(s string, list ...string) bool {
	for _, l := range list {
		if s == l {
			return true
		}
	}
	return false
}

// ValidID tells whether s can be the id of a book or a record.
func ValidID(s string) bool { return idRe.MatchString(s) }

// Validate checks one record against the rules. now is the server's clock:
// an updated_at up to 24 hours ahead of it is accepted, as a device's clock
// may run ahead.
func Validate(r Record, now time.Time) *FieldError {
	switch {
	case !idRe.MatchString(r.Book):
		return fail("book", "is not an id")
	case !idRe.MatchString(r.ID):
		return fail("id", "is not an id")
	}
	if n := utf8.RuneCountInString(r.DeviceID); n < 1 || n > 64 {
		return fail("device_id", "must be 1 to 64 characters")
	}
	if r.UpdatedAt < minTime || r.UpdatedAt > now.UnixMilli()+day {
		return fail("updated_at", "must be between 2000-01-01 and 24 hours from now")
	}
	var err *FieldError
	switch r.Kind {
	case KindTx:
		err = check(r.Body, func(t Tx) *FieldError { return checkTx(r.Book, t) })
	case KindAccount:
		err = check(r.Body, checkAccount)
	case KindCategory:
		err = check(r.Body, func(c Category) *FieldError { return checkCategory(r.ID, c) })
	case KindPerson:
		err = check(r.Body, func(p Person) *FieldError { return checkName(p.Name) })
	case KindSetting:
		err = check(r.Body, checkSetting)
	case KindBank:
		err = check(r.Body, checkBank)
	case KindPlanned:
		err = check(r.Body, checkPlanned)
	case KindGoal:
		err = check(r.Body, checkGoal)
	case KindSaving:
		err = check(r.Body, checkSaving)
	case KindLoan:
		err = check(r.Body, checkLoan)
	case KindPicture:
		err = check(r.Body, checkPicture)
	default:
		return fail("kind", "is not known to this server: it may need an upgrade")
	}
	if err != nil {
		return err.Prefix("body")
	}
	return nil
}

// check decodes body as a T with no unknown fields and applies rule.
func check[T any](body json.RawMessage, rule func(T) *FieldError) *FieldError {
	v, err := decode[T](body)
	if err != nil {
		return &FieldError{Message: err.Error()}
	}
	return rule(v)
}

func decode[T any](body json.RawMessage) (T, error) {
	var v T
	b := bytes.TrimSpace(body)
	if len(b) == 0 || b[0] != '{' {
		return v, errors.New("must be a JSON object")
	}
	dec := json.NewDecoder(bytes.NewReader(b))
	dec.DisallowUnknownFields()
	if err := dec.Decode(&v); err != nil {
		var te *json.UnmarshalTypeError
		if errors.As(err, &te) {
			// Only the last name: how the path is written changed between Go versions.
			return v, fmt.Errorf("%s has the wrong type", te.Field[strings.LastIndexByte(te.Field, '.')+1:])
		}
		return v, errors.New(strings.TrimPrefix(err.Error(), "json: "))
	}
	if _, err := dec.Token(); !errors.Is(err, io.EOF) {
		return v, errors.New("must be one JSON object")
	}
	return v, nil
}

// ParseTx reads the body of an operation that Validate has accepted.
func ParseTx(body json.RawMessage) (Tx, error) { return decode[Tx](body) }

func checkTx(book string, t Tx) *FieldError {
	if !oneOf(t.Type, "expense", "income", "transfer", "refund", "compensation", "pledge", "give_back", "gift", "opening", "adjustment") {
		return fail("type", "is not a type of operation")
	}
	if !validDate(t.Date) {
		return fail("date", "is not a date")
	}
	switch {
	case utf8.RuneCountInString(t.Party) > maxParty:
		return fail("party", "is too long")
	case utf8.RuneCountInString(t.Note) > maxNote:
		return fail("note", "is too long")
	case t.Payer != "" && !idRe.MatchString(t.Payer):
		return fail("payer", "is not an id")
	case t.Pair != "" && (!idRe.MatchString(t.Pair) || t.Pair == book):
		return fail("pair", "is not another book")
	case t.Settles != "" && !idRe.MatchString(t.Settles):
		return fail("settles", "is not an id")
	case len(t.Lines) < 2 || len(t.Lines) > maxLines:
		return fail("lines", fmt.Sprintf("must have 2 to %d items", maxLines))
	}
	var sum int64
	for i, l := range t.Lines {
		if err := checkLine(l); err != nil {
			return err.Prefix(fmt.Sprintf("lines[%d]", i))
		}
		sum += l.Value // at most maxLines*maxAmount: no overflow
	}
	if sum != 0 {
		return fail("lines", "do not add up to zero")
	}
	return nil
}

func checkLine(l Line) *FieldError {
	switch {
	case !accRe.MatchString(l.Acc):
		return fail("acc", "is not an account")
	case !oneOf(l.Currency, currencies...):
		return fail("currency", "is not a currency")
	case l.Amount == 0 || !bounded(l.Amount):
		return fail("amount", "is out of range")
	case !bounded(l.Value) || (l.Value != 0 && (l.Value > 0) != (l.Amount > 0)):
		return fail("value", "is out of range")
	case l.Currency == base && l.Value != l.Amount:
		return fail("value", "differs from the amount")
	case l.Currency != base && !strings.HasPrefix(l.Acc, "a:"):
		return fail("currency", "only an account holds a foreign currency")
	}
	return nil
}

func bounded(v int64) bool { return v >= -maxAmount && v <= maxAmount }

func validDate(s string) bool {
	_, err := time.Parse(time.DateOnly, s)
	return err == nil
}

func checkName(s string) *FieldError {
	if n := utf8.RuneCountInString(s); n < 1 || n > maxName || n != utf8.RuneCountInString(strings.TrimSpace(s)) {
		return fail("name", "must be 1 to 64 characters, without spaces at the ends")
	}
	return nil
}

func checkOrder(n int) *FieldError {
	if n < 0 || n > maxOrder {
		return fail("order", "is out of range")
	}
	return nil
}

func checkAccount(a Account) *FieldError {
	if err := checkName(a.Name); err != nil {
		return err
	}
	if !oneOf(a.Type, "card", "cash", "deposit", "bond", "crypto", "other", "loan") {
		return fail("type", "is not a type of account")
	}
	if !oneOf(a.Currency, currencies...) {
		return fail("currency", "is not a currency")
	}
	return checkOrder(a.Order)
}

func checkCategory(id string, c Category) *FieldError {
	if err := checkName(c.Name); err != nil {
		return err
	}
	switch {
	case !oneOf(c.Side, "expense", "income"):
		return fail("side", "must be expense or income")
	case c.Parent != "" && (!idRe.MatchString(c.Parent) || c.Parent == id):
		return fail("parent", "is not another category")
	case c.Icon != "" && !idRe.MatchString(c.Icon):
		return fail("icon", "is not an icon name")
	}
	return checkOrder(c.Order)
}

func checkSetting(s Setting) *FieldError {
	if utf8.RuneCountInString(s.Value) > maxSetting {
		return fail("value", "is too long")
	}
	return nil
}

func checkBank(b Bank) *FieldError {
	switch {
	case !idRe.MatchString(b.Account):
		return fail("account", "is not an id")
	case b.At < minTime:
		return fail("at", "is before 2000-01-01")
	case b.Amount == 0 || !bounded(b.Amount):
		return fail("amount", "is out of range")
	case utf8.RuneCountInString(b.Description) > maxNote:
		return fail("description", "is too long")
	case b.MCC < 0 || b.MCC > maxMCC:
		return fail("mcc", "is not a merchant category code")
	case b.Tx != "" && !idRe.MatchString(b.Tx):
		return fail("tx", "is not an id")
	case b.Tx != "" && b.Skip:
		return fail("skip", "it is recorded already")
	}
	return nil
}

func checkGoal(g Goal) *FieldError {
	if err := checkName(g.Name); err != nil {
		return err
	}
	switch {
	case g.Price <= 0 || !bounded(g.Price):
		return fail("price", "is out of range")
	case !oneOf(g.Currency, currencies...):
		return fail("currency", "is not a currency")
	case g.By != "" && !validDate(g.By):
		return fail("by", "is not a date")
	case g.Monthly < 0 || !bounded(g.Monthly):
		return fail("monthly", "is out of range")
	case utf8.RuneCountInString(g.Link) > maxLink:
		return fail("link", "is too long")
	case g.Bought != "" && !idRe.MatchString(g.Bought):
		return fail("bought", "is not an id")
	}
	return checkOrder(g.Order)
}

func checkSaving(s Saving) *FieldError {
	switch {
	case !idRe.MatchString(s.Goal):
		return fail("goal", "is not an id")
	case !validDate(s.Date):
		return fail("date", "is not a date")
	case s.Amount == 0 || !bounded(s.Amount):
		return fail("amount", "is out of range")
	}
	return nil
}

func checkLoan(l Loan) *FieldError {
	switch {
	case !percentRe.MatchString(l.Percent):
		return fail("percent", "is not a rate")
	case !oneOf(l.Kind, "annuity", "equal_parts"):
		return fail("kind", "must be annuity or equal_parts")
	case !validDate(l.Next):
		return fail("next", "is not a date")
	case l.Months < 0 || l.Months > maxMonths:
		return fail("months", "is out of range")
	case l.Payment < 0 || !bounded(l.Payment):
		return fail("payment", "is out of range")
	case (l.Months == 0) == (l.Payment == 0):
		return fail("months", "either months or payment")
	case l.Total < 0 || !bounded(l.Total):
		return fail("total", "is out of range")
	}
	return nil
}

// A picture is small and nothing but a JPEG: the clients show it as it is.
func checkPicture(p Picture) *FieldError {
	if len(p.JPEG) > maxPicture {
		return fail("jpeg", "is too large")
	}
	b, err := base64.StdEncoding.DecodeString(p.JPEG)
	if err != nil || len(p.JPEG) > 0 && !bytes.HasPrefix(b, []byte{0xFF, 0xD8, 0xFF}) {
		return fail("jpeg", "is not a JPEG in Base64")
	}
	return nil
}

func checkPlanned(p Planned) *FieldError {
	switch {
	case !validDate(p.First):
		return fail("first", "is not a date")
	case !oneOf(p.Every, "once", "week", "month", "quarter", "half_year", "year"):
		return fail("every", "is not known to this server: it may need an upgrade")
	case p.Done != "" && !validDate(p.Done):
		return fail("done", "is not a date")
	case p.Last != "" && !validDate(p.Last):
		return fail("last", "is not a date")
	case p.Remind < 0 || p.Remind > maxRemind:
		return fail("remind", "must be 0 to 31 days")
	case !oneOf(p.Mode, "expense", "income", "transfer"):
		return fail("mode", "must be expense, income or transfer")
	case p.Amount <= 0 || !bounded(p.Amount):
		return fail("amount", "is out of range")
	case p.Own < 0 || p.Own >= p.Amount:
		return fail("own", "is out of range")
	case !oneOf(p.Whose, "", "mine", "shared", "split"):
		return fail("whose", "must be mine, shared or split")
	case utf8.RuneCountInString(p.Party) > maxParty:
		return fail("party", "is too long")
	case utf8.RuneCountInString(p.Note) > maxNote:
		return fail("note", "is too long")
	}
	for name, id := range map[string]string{"source": p.Source, "person": p.Person, "target": p.Target, "category": p.Category} {
		if id != "" && !idRe.MatchString(id) {
			return fail(name, "is not an id")
		}
	}
	return nil
}

// CheckPair tells whether two halves of one operation agree: each names the
// other's book, both are of one type and day, and what a person and the
// family owe each other is the same sum in both, with opposite signs. The
// category and the words may differ.
func CheckPair(bookA string, a Tx, bookB string, b Tx) *FieldError {
	switch {
	case a.Pair != bookB || b.Pair != bookA:
		return fail("pair", "the other half names another book")
	case a.Type != b.Type:
		return fail("type", "differs from the other half")
	case a.Date != b.Date:
		return fail("date", "differs from the other half")
	}
	sums := map[string]int64{}
	for _, l := range append(append([]Line{}, a.Lines...), b.Lines...) {
		if strings.HasPrefix(l.Acc, "s:") {
			sums[l.Acc] += l.Value
		}
	}
	for _, s := range sums {
		if s != 0 {
			return fail("lines", "do not agree with the other half")
		}
	}
	return nil
}
