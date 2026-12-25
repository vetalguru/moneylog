package config

import (
	"path/filepath"
	"testing"
)

func TestFromEnvDefaults(t *testing.T) {
	c, err := FromEnv(func(string) string { return "" })
	if err != nil {
		t.Fatal(err)
	}
	if c.Addr != ":8080" || c.DataDir != "./data" {
		t.Fatalf("defaults: got %+v", c)
	}
}

func TestFromEnvOverrides(t *testing.T) {
	env := map[string]string{"MONEYLOG_ADDR": "127.0.0.1:9000", "MONEYLOG_DATA": "/data"}
	c, err := FromEnv(func(k string) string { return env[k] })
	if err != nil {
		t.Fatal(err)
	}
	if c.Addr != "127.0.0.1:9000" || c.DataDir != "/data" {
		t.Fatalf("overrides: got %+v", c)
	}
}

func TestEnsureDataDir(t *testing.T) {
	dir := filepath.Join(t.TempDir(), "a", "b")
	if err := (Config{DataDir: dir}).EnsureDataDir(); err != nil {
		t.Fatal(err)
	}
}

func TestDBPath(t *testing.T) {
	c := Config{DataDir: "/data"}
	if got := c.DBPath(); got != "/data/moneylog.db" {
		t.Fatalf("got %q, want /data/moneylog.db", got)
	}
}

func TestBackupDefaults(t *testing.T) {
	c, err := FromEnv(func(k string) string {
		if k == "MONEYLOG_DATA" {
			return "/data"
		}
		return ""
	})
	if err != nil {
		t.Fatal(err)
	}
	if c.BackupDir != "/data/backups" || c.BackupKeep != 14 || c.BackupAt == nil || c.BackupAt.String() != "03:30" {
		t.Fatalf("backup defaults: dir %q keep %d at %v", c.BackupDir, c.BackupKeep, c.BackupAt)
	}
}

func TestBackupOverridesAndOff(t *testing.T) {
	env := map[string]string{"MONEYLOG_BACKUP_DIR": "/backups", "MONEYLOG_BACKUP_KEEP": "30", "MONEYLOG_BACKUP_TIME": "4:05"}
	c, err := FromEnv(func(k string) string { return env[k] })
	if err != nil {
		t.Fatal(err)
	}
	if c.BackupDir != "/backups" || c.BackupKeep != 30 || c.BackupAt.String() != "04:05" {
		t.Fatalf("overrides: dir %q keep %d at %v", c.BackupDir, c.BackupKeep, c.BackupAt)
	}
	env["MONEYLOG_BACKUP_TIME"] = "off"
	c, err = FromEnv(func(k string) string { return env[k] })
	if err != nil || c.BackupAt != nil {
		t.Fatalf("off: at %v, err %v; want nil, nil", c.BackupAt, err)
	}
}

func TestBackupBadValues(t *testing.T) {
	for k, v := range map[string]string{
		"MONEYLOG_BACKUP_KEEP": "0",
		"MONEYLOG_BACKUP_TIME": "25:00",
	} {
		env := map[string]string{k: v}
		_, err := FromEnv(func(k string) string { return env[k] })
		if err == nil {
			t.Errorf("%s=%q accepted, want an error", k, v)
		}
	}
	env := map[string]string{"MONEYLOG_BACKUP_KEEP": "many"}
	if _, err := FromEnv(func(k string) string { return env[k] }); err == nil {
		t.Error("MONEYLOG_BACKUP_KEEP=many accepted, want an error")
	}
}
