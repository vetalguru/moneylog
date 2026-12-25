// Command moneylog is the moneylog server.
//
// Usage:
//
//	moneylog              run the server
//	moneylog version      print the version
//	moneylog healthcheck  exit 0 if the local server answers /healthz
//	                     (the container's HEALTHCHECK: the image has no shell)
//	moneylog adduser ...  add a user (see "moneylog adduser" for the flags);
//	                     the password is read from stdin
//	moneylog backup [-keep N] [DIR]
//	                     copy the database into DIR (safe while the server
//	                     runs) and keep the newest N copies
//
// The server also makes a copy every night at MONEYLOG_BACKUP_TIME.
package main

import (
	"context"
	"errors"
	"fmt"
	"log/slog"
	"net"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"

	// Time zone data inside the binary: the image has no /usr/share/zoneinfo.
	_ "time/tzdata"

	"github.com/vetalguru/moneylog/server/internal/buildinfo"
	"github.com/vetalguru/moneylog/server/internal/config"
	"github.com/vetalguru/moneylog/server/internal/httpapi"
	"github.com/vetalguru/moneylog/server/internal/store"
)

func main() {
	os.Exit(run(os.Args[1:]))
}

func run(args []string) int {
	log := slog.New(slog.NewTextHandler(os.Stderr, nil))

	cfg, err := config.FromEnv(os.Getenv)
	if err != nil {
		log.Error("config", "err", err)
		return 1
	}

	if len(args) > 0 {
		switch args[0] {
		case "version":
			info := buildinfo.Current()
			fmt.Printf("moneylog %s (%s), API %s\n", info.Version, info.Commit, info.APIVersion)
			return 0
		case "healthcheck":
			return healthcheck(cfg.Addr)
		case "adduser":
			if err := cfg.EnsureDataDir(); err != nil {
				log.Error("data dir", "err", err)
				return 1
			}
			return addUser(context.Background(), args[1:], os.Stdin, os.Stdout, os.Stderr, cfg.DBPath(), time.Now().UTC())
		case "passwd":
			return passwd(context.Background(), args[1:], os.Stdin, os.Stdout, os.Stderr, cfg.DBPath())
		case "users":
			return listUsers(context.Background(), os.Stdout, os.Stderr, cfg.DBPath())
		case "backup":
			return backupCmd(context.Background(), args[1:], os.Stdout, os.Stderr, cfg.DBPath(), cfg.BackupDir, cfg.BackupKeep, time.Now())
		default:
			fmt.Fprintf(os.Stderr, "unknown command %q\n", args[0])
			return 2
		}
	}

	if err := cfg.EnsureDataDir(); err != nil {
		log.Error("data dir", "err", err)
		return 1
	}

	st, err := store.Open(context.Background(), cfg.DBPath())
	if err != nil {
		log.Error("database", "err", err)
		return 1
	}
	defer st.Close()

	handler := httpapi.NewHandler(buildinfo.Current(), log, st, func() time.Time { return time.Now().UTC() })
	srv := &http.Server{
		Addr:              cfg.Addr,
		Handler:           handler,
		ReadHeaderTimeout: 5 * time.Second,
		ReadTimeout:       30 * time.Second,
		WriteTimeout:      30 * time.Second,
		IdleTimeout:       2 * time.Minute,
		MaxHeaderBytes:    16 << 10,
	}

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	if cfg.BackupAt != nil {
		go nightly(ctx, log, st, cfg.BackupDir, cfg.BackupKeep, *cfg.BackupAt, time.Now, time.After)
	} else {
		log.Info("nightly backup off")
	}

	errc := make(chan error, 1)
	go func() {
		log.Info("listening", "addr", cfg.Addr, "version", buildinfo.Version, "data", cfg.DataDir)
		errc <- srv.ListenAndServe()
	}()

	select {
	case err := <-errc:
		if !errors.Is(err, http.ErrServerClosed) {
			log.Error("serve", "err", err)
			return 1
		}
	case <-ctx.Done():
		log.Info("shutting down")
		shutdownCtx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
		defer cancel()
		if err := srv.Shutdown(shutdownCtx); err != nil {
			log.Error("shutdown", "err", err)
			return 1
		}
	}
	return 0
}

// healthcheck asks the server on this machine for /healthz.
func healthcheck(addr string) int {
	_, port, err := net.SplitHostPort(addr)
	if err != nil {
		fmt.Fprintln(os.Stderr, err)
		return 1
	}
	ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
	defer cancel()
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, "http://127.0.0.1:"+port+"/healthz", nil)
	if err != nil {
		fmt.Fprintln(os.Stderr, err)
		return 1
	}
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		fmt.Fprintln(os.Stderr, err)
		return 1
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		fmt.Fprintln(os.Stderr, "status", resp.StatusCode)
		return 1
	}
	return 0
}
