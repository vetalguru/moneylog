package httpapi

import (
	"context"
	"errors"
	"math"
	"net/http"
	"strconv"
	"strings"
	"unicode/utf8"

	"github.com/vetalguru/moneylog/server/internal/auth"
	"github.com/vetalguru/moneylog/server/internal/store"
)

const loginBodyLimit = 4096

type loginRequest struct {
	Login      string `json:"login"`
	Password   string `json:"password"`
	DeviceName string `json:"device_name"`
}

type userJSON struct {
	ID          int64  `json:"id"`
	Login       string `json:"login"`
	DisplayName string `json:"display_name"`
	HouseholdID int64  `json:"household_id"`
}

type loginResponse struct {
	Token string   `json:"token"`
	User  userJSON `json:"user"`
}

// dummyHash is verified when the login is unknown, so a wrong login takes
// as long as a wrong password and does not reveal which logins exist.
var dummyHash = func() string {
	h, err := auth.HashPassword("moneylog-dummy-password")
	if err != nil {
		panic(err)
	}
	return h
}()

func (a *api) login(w http.ResponseWriter, r *http.Request) {
	var req loginRequest
	if !a.readJSON(w, r, loginBodyLimit, &req) {
		return
	}
	login, err := auth.NormalizeLogin(req.Login)
	if err != nil {
		a.fail(w, http.StatusUnprocessableEntity, apiError{Error: "invalid_field", Field: "login", Message: err.Error()})
		return
	}
	if n := utf8.RuneCountInString(req.Password); n < 1 || n > auth.MaxPasswordLen {
		a.fail(w, http.StatusUnprocessableEntity, apiError{Error: "invalid_field", Field: "password", Message: "password must be 1 to 256 characters"})
		return
	}
	device := strings.TrimSpace(req.DeviceName)
	if n := utf8.RuneCountInString(device); n < 1 || n > 64 {
		a.fail(w, http.StatusUnprocessableEntity, apiError{Error: "invalid_field", Field: "device_name", Message: "device_name must be 1 to 64 characters"})
		return
	}

	now := a.now()
	if wait := a.limit.wait(login, now); wait > 0 {
		a.log.Warn("sign-in refused: too many attempts", "login", login)
		w.Header().Set("Retry-After", strconv.Itoa(int(math.Ceil(wait.Seconds()))))
		a.fail(w, http.StatusTooManyRequests, apiError{Error: "too_many_attempts", Message: "too many wrong passwords: try again later"})
		return
	}

	ctx := r.Context()
	u, hash, err := a.store.UserByLogin(ctx, login)
	switch {
	case errors.Is(err, store.ErrNotFound):
		_, _ = auth.VerifyPassword(req.Password, dummyHash)
		a.limit.fail(login, now)
		a.unauthorized(w, "wrong login or password")
		return
	case err != nil:
		a.internal(w, err)
		return
	}
	ok, err := auth.VerifyPassword(req.Password, hash)
	if err != nil {
		a.internal(w, err)
		return
	}
	if !ok {
		a.log.Info("sign-in refused", "login", login)
		a.limit.fail(login, now)
		a.unauthorized(w, "wrong login or password")
		return
	}
	a.limit.reset(login)

	tok, sum, err := auth.NewToken()
	if err != nil {
		a.internal(w, err)
		return
	}
	if err := a.store.CreateToken(ctx, u.ID, sum, device, a.now()); err != nil {
		a.internal(w, err)
		return
	}
	a.log.Info("signed in", "login", login, "device", device)
	a.writeJSON(w, http.StatusOK, loginResponse{Token: tok, User: toUserJSON(u)})
}

// logout deletes the token of the device that asks, so a lost copy of it is
// of no use.
func (a *api) logout(w http.ResponseWriter, r *http.Request) {
	_, tok, _ := strings.Cut(r.Header.Get("Authorization"), " ")
	if err := a.store.DeleteToken(r.Context(), auth.TokenHash(tok)); err != nil {
		a.internal(w, err)
		return
	}
	w.WriteHeader(http.StatusNoContent)
}

func toUserJSON(u store.User) userJSON {
	return userJSON{ID: u.ID, Login: u.Login, DisplayName: u.DisplayName, HouseholdID: u.HouseholdID}
}

func (a *api) unauthorized(w http.ResponseWriter, msg string) {
	w.Header().Set("WWW-Authenticate", "Bearer")
	a.fail(w, http.StatusUnauthorized, apiError{Error: "unauthorized", Message: msg})
}

func (a *api) internal(w http.ResponseWriter, err error) {
	a.log.Error("internal error", "err", err)
	a.fail(w, http.StatusInternalServerError, apiError{Error: "internal"})
}

type ctxKey struct{}

// requireUser lets the request through only with a known bearer token, and
// puts its user in the request context.
func (a *api) requireUser(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		scheme, tok, found := strings.Cut(r.Header.Get("Authorization"), " ")
		if !found || !strings.EqualFold(scheme, "Bearer") || tok == "" {
			a.unauthorized(w, "missing or unknown token")
			return
		}
		u, err := a.store.UserByToken(r.Context(), auth.TokenHash(tok), a.now())
		switch {
		case errors.Is(err, store.ErrNotFound):
			a.unauthorized(w, "missing or unknown token")
			return
		case err != nil:
			a.internal(w, err)
			return
		}
		next.ServeHTTP(w, r.WithContext(context.WithValue(r.Context(), ctxKey{}, u)))
	})
}

// userFrom returns the signed-in user that requireUser stored.
func userFrom(ctx context.Context) (store.User, bool) {
	u, ok := ctx.Value(ctxKey{}).(store.User)
	return u, ok
}
