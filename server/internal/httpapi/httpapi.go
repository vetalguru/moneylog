// Package httpapi serves the REST API.
package httpapi

import (
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"log/slog"
	"net/http"
	"time"

	"github.com/vetalguru/moneylog/server/internal/buildinfo"
	"github.com/vetalguru/moneylog/server/internal/store"
	"github.com/vetalguru/offline-sync/go/loginlimit"
)

type api struct {
	store *store.Store
	now   func() time.Time
	log   *slog.Logger
	limit *loginlimit.Limiter
}

// NewHandler returns the HTTP handler of the server. now is the clock, so
// tests can fix it.
func NewHandler(info buildinfo.Info, log *slog.Logger, st *store.Store, now func() time.Time) http.Handler {
	a := &api{store: st, now: now, log: log, limit: loginlimit.New()}
	mux := http.NewServeMux()

	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, _ *http.Request) {
		w.Header().Set("Content-Type", "text/plain; charset=utf-8")
		_, _ = w.Write([]byte("ok\n"))
	})

	mux.HandleFunc("GET /api/version", func(w http.ResponseWriter, _ *http.Request) {
		a.writeJSON(w, http.StatusOK, info)
	})

	mux.HandleFunc("POST /api/v1/auth/login", a.login)
	mux.Handle("POST /api/v1/auth/logout", a.requireUser(http.HandlerFunc(a.logout)))
	mux.Handle("GET /api/v1/books", a.requireUser(http.HandlerFunc(a.books)))
	mux.Handle("POST /api/v1/sync", a.requireUser(http.HandlerFunc(a.sync)))

	return securityHeaders(mux)
}

// apiError is the body of every error response.
type apiError struct {
	Error   string `json:"error"`
	Field   string `json:"field,omitempty"`
	Message string `json:"message,omitempty"`
}

func (a *api) writeJSON(w http.ResponseWriter, status int, v any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	if err := json.NewEncoder(w).Encode(v); err != nil {
		a.log.Error("write response", "err", err)
	}
}

func (a *api) fail(w http.ResponseWriter, status int, e apiError) {
	a.writeJSON(w, status, e)
}

// readJSON decodes exactly one JSON object of at most limit bytes into v,
// refusing unknown keys. It writes the error response itself and returns
// false when the body is not acceptable.
func (a *api) readJSON(w http.ResponseWriter, r *http.Request, limit int64, v any) bool {
	dec := json.NewDecoder(http.MaxBytesReader(w, r.Body, limit))
	dec.DisallowUnknownFields()
	err := dec.Decode(v)
	if err == nil {
		if dec.Decode(&struct{}{}) != io.EOF {
			a.fail(w, http.StatusBadRequest, apiError{Error: "bad_json", Message: "one JSON object expected"})
			return false
		}
		return true
	}
	var tooBig *http.MaxBytesError
	if errors.As(err, &tooBig) {
		a.fail(w, http.StatusRequestEntityTooLarge, apiError{Error: "too_large", Message: fmt.Sprintf("request body is larger than %d bytes", limit)})
		return false
	}
	a.fail(w, http.StatusBadRequest, apiError{Error: "bad_json", Message: err.Error()})
	return false
}

// securityHeaders adds the headers every response carries.
func securityHeaders(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		h := w.Header()
		h.Set("X-Content-Type-Options", "nosniff")
		h.Set("X-Frame-Options", "DENY")
		h.Set("Referrer-Policy", "no-referrer")
		h.Set("Cache-Control", "no-store")
		next.ServeHTTP(w, r)
	})
}
