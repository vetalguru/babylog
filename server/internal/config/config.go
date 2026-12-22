// Package config reads the server settings from the environment.
package config

import (
	"fmt"
	"os"
	"path/filepath"
)

// Config is the server configuration.
type Config struct {
	// Addr is the listen address, BABYLOG_ADDR, default ":8080".
	Addr string
	// DataDir holds the database, BABYLOG_DATA, default "./data".
	DataDir string
}

// FromEnv reads the configuration from environment variables.
func FromEnv(getenv func(string) string) (Config, error) {
	c := Config{
		Addr:    getenv("BABYLOG_ADDR"),
		DataDir: getenv("BABYLOG_DATA"),
	}
	if c.Addr == "" {
		c.Addr = ":8080"
	}
	if c.DataDir == "" {
		c.DataDir = "./data"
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
func (c Config) DBPath() string { return filepath.Join(c.DataDir, "babylog.db") }
