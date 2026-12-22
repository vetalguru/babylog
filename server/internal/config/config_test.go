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
	env := map[string]string{"BABYLOG_ADDR": "127.0.0.1:9000", "BABYLOG_DATA": "/data"}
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
	if got := c.DBPath(); got != "/data/babylog.db" {
		t.Fatalf("got %q, want /data/babylog.db", got)
	}
}
