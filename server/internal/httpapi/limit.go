package httpapi

import (
	"sync"
	"time"
)

// Sign-in attempts: after loginMaxFails wrong passwords for one login within
// loginWindow, that login is refused until the oldest failure leaves the
// window. It is keyed by login and not by address: behind Tailscale serve
// every request comes from the same proxy address.
const (
	loginMaxFails = 10
	loginWindow   = 15 * time.Minute
	// loginMaxKeys bounds the memory a flood of made-up logins can take.
	loginMaxKeys = 10_000
)

type loginLimiter struct {
	mu    sync.Mutex
	fails map[string][]time.Time
}

func newLoginLimiter() *loginLimiter {
	return &loginLimiter{fails: map[string][]time.Time{}}
}

// recent drops the failures that left the window and returns the rest.
// The caller holds mu.
func (l *loginLimiter) recent(login string, now time.Time) []time.Time {
	kept := l.fails[login][:0]
	for _, t := range l.fails[login] {
		if now.Sub(t) < loginWindow {
			kept = append(kept, t)
		}
	}
	if len(kept) == 0 {
		delete(l.fails, login)
		return nil
	}
	l.fails[login] = kept
	return kept
}

// wait is how long the login must wait before the next try; 0 when it may try now.
func (l *loginLimiter) wait(login string, now time.Time) time.Duration {
	l.mu.Lock()
	defer l.mu.Unlock()
	f := l.recent(login, now)
	if len(f) < loginMaxFails {
		return 0
	}
	return f[len(f)-loginMaxFails].Add(loginWindow).Sub(now)
}

// fail records a wrong password for the login.
func (l *loginLimiter) fail(login string, now time.Time) {
	l.mu.Lock()
	defer l.mu.Unlock()
	if _, known := l.fails[login]; !known && len(l.fails) >= loginMaxKeys {
		for k := range l.fails {
			l.recent(k, now)
		}
		if len(l.fails) >= loginMaxKeys {
			l.fails = map[string][]time.Time{}
		}
	}
	l.fails[login] = append(l.recent(login, now), now)
}

// reset forgets the login's failures after a successful sign-in.
func (l *loginLimiter) reset(login string) {
	l.mu.Lock()
	defer l.mu.Unlock()
	delete(l.fails, login)
}
