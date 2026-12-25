// Package config reads the server settings from the environment.
package config

import (
	"fmt"
	"os"
	"path/filepath"
	"strconv"

	"github.com/vetalguru/moneylog/server/internal/backup"
)

// Config is the server configuration.
type Config struct {
	// Addr is the listen address, MONEYLOG_ADDR, default ":8080".
	Addr string
	// DataDir holds the database, MONEYLOG_DATA, default "./data".
	DataDir string
	// BackupDir receives the nightly copies, MONEYLOG_BACKUP_DIR, default
	// DataDir/backups.
	BackupDir string
	// BackupKeep is how many copies to keep, MONEYLOG_BACKUP_KEEP, default 14.
	BackupKeep int
	// BackupAt is when the nightly copy is made, in the zone set by TZ,
	// MONEYLOG_BACKUP_TIME (HH:MM or "off"), default 03:30. Nil means off.
	BackupAt *backup.Clock
}

// FromEnv reads the configuration from environment variables.
func FromEnv(getenv func(string) string) (Config, error) {
	c := Config{
		Addr:    getenv("MONEYLOG_ADDR"),
		DataDir: getenv("MONEYLOG_DATA"),
	}
	if c.Addr == "" {
		c.Addr = ":8080"
	}
	if c.DataDir == "" {
		c.DataDir = "./data"
	}

	c.BackupDir = getenv("MONEYLOG_BACKUP_DIR")
	if c.BackupDir == "" {
		c.BackupDir = filepath.Join(c.DataDir, "backups")
	}
	c.BackupKeep = 14
	if v := getenv("MONEYLOG_BACKUP_KEEP"); v != "" {
		n, err := strconv.Atoi(v)
		if err != nil || n < 1 {
			return Config{}, fmt.Errorf("MONEYLOG_BACKUP_KEEP=%q: want a whole number, 1 or more", v)
		}
		c.BackupKeep = n
	}
	switch v := getenv("MONEYLOG_BACKUP_TIME"); v {
	case "off":
	case "":
		c.BackupAt = &backup.Clock{Hour: 3, Minute: 30}
	default:
		at, err := backup.ParseClock(v)
		if err != nil {
			return Config{}, fmt.Errorf("MONEYLOG_BACKUP_TIME: %w", err)
		}
		c.BackupAt = &at
	}
	return c, nil
}

// EnsureDataDir creates the data directory if it does not exist.
func (c Config) EnsureDataDir() error {
	if err := os.MkdirAll(c.DataDir, 0o750); err != nil {
		return fmt.Errorf("create data dir %q: %w", c.DataDir, err)
	}
	return nil
}

// DBPath is the SQLite database file inside the data directory.
func (c Config) DBPath() string { return filepath.Join(c.DataDir, "moneylog.db") }
