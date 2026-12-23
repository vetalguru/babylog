package store

import (
	"context"
	"crypto/sha256"
	"errors"
	"os"
	"path/filepath"
	"testing"
)

// Every store call must return an error, not panic or report success, when
// the database is gone (a closed handle stands in for a broken disk).
func TestClosedDatabaseFailsEveryCall(t *testing.T) {
	ctx := context.Background()
	s, _ := openTemp(t)
	if err := s.Close(); err != nil {
		t.Fatal(err)
	}
	u := User{ID: 1, HouseholdID: 1, Login: "vetal"}
	nu := NewUser{HouseholdID: 1, Login: "vetal", DisplayName: "V", PasswordHash: "$argon2id$x"}
	calls := map[string]func() error{
		"SchemaVersion":   func() error { _, err := s.SchemaVersion(ctx); return err },
		"CreateHousehold": func() error { _, err := s.CreateHousehold(ctx, "Home", t0); return err },
		"HouseholdExists": func() error { _, err := s.HouseholdExists(ctx, 1); return err },
		"CreateUser":      func() error { _, err := s.CreateUser(ctx, nu, t0); return err },
		"CreateHouseholdWithUser": func() error {
			_, err := s.CreateHouseholdWithUser(ctx, "Home", nu, t0)
			return err
		},
		"UserByLogin": func() error { _, _, err := s.UserByLogin(ctx, "vetal"); return err },
		"CreateToken": func() error { return s.CreateToken(ctx, 1, sha256.Sum256([]byte("t")), "phone", t0) },
		"UserByToken": func() error { _, err := s.UserByToken(ctx, sha256.Sum256([]byte("t")), t0); return err },
		"SetPassword": func() error { _, err := s.SetPassword(ctx, "vetal", "$argon2id$y", true); return err },
		"Users":       func() error { _, err := s.Users(ctx); return err },
		"Sync":        func() error { _, err := s.Sync(ctx, u, 0, nil, nil, 10); return err },
		"SyncAll":     func() error { _, err := s.SyncAll(ctx, u, 0, Push{}, 10); return err },
		"Photo":       func() error { _, err := s.Photo(ctx, 1, evID(1)); return err },
		"MarkPhotoUploaded": func() error {
			return s.MarkPhotoUploaded(ctx, 1, evID(1), "0000000000000000000000000000000000000000000000000000000000000000")
		},
		"BackupTo": func() error { return s.BackupTo(ctx, filepath.Join(t.TempDir(), "copy.db")) },
	}
	for name, call := range calls {
		if err := call(); err == nil {
			t.Errorf("%s on a closed database: no error", name)
		}
	}
}

func TestSetPassword(t *testing.T) {
	ctx := context.Background()
	f := newFixture(t)
	s := f.s
	if err := s.CreateToken(ctx, f.dad.ID, sha256.Sum256([]byte("a1")), "phone", t0); err != nil {
		t.Fatal(err)
	}
	if err := s.CreateToken(ctx, f.dad.ID, sha256.Sum256([]byte("a2")), "web", t0); err != nil {
		t.Fatal(err)
	}

	// Keep the devices signed in.
	gone, err := s.SetPassword(ctx, f.dad.Login, "$argon2id$new1", false)
	if err != nil || gone != 0 {
		t.Fatalf("SetPassword keep: gone %d, err %v", gone, err)
	}
	if _, hash, _ := s.UserByLogin(ctx, f.dad.Login); hash != "$argon2id$new1" {
		t.Fatalf("hash %q after SetPassword", hash)
	}
	if _, err := s.UserByToken(ctx, sha256.Sum256([]byte("a1")), t0); err != nil {
		t.Fatalf("token gone without sign-out: %v", err)
	}

	// Sign every device out; the other user's tokens stay.
	if err := s.CreateToken(ctx, f.mom.ID, sha256.Sum256([]byte("b1")), "phone", t0); err != nil {
		t.Fatal(err)
	}
	gone, err = s.SetPassword(ctx, f.dad.Login, "$argon2id$new2", true)
	if err != nil || gone != 2 {
		t.Fatalf("SetPassword sign-out: gone %d, err %v; want 2", gone, err)
	}
	if _, err := s.UserByToken(ctx, sha256.Sum256([]byte("a2")), t0); !errors.Is(err, ErrNotFound) {
		t.Fatalf("signed-out token still works: %v", err)
	}
	if _, err := s.UserByToken(ctx, sha256.Sum256([]byte("b1")), t0); err != nil {
		t.Fatalf("other user's token lost: %v", err)
	}

	if _, err := s.SetPassword(ctx, "nobody", "$argon2id$x", true); !errors.Is(err, ErrNotFound) {
		t.Fatalf("unknown login: %v, want ErrNotFound", err)
	}
}

func TestUsersListsDevicesAndLastUse(t *testing.T) {
	ctx := context.Background()
	f := newFixture(t)
	s := f.s
	if err := s.CreateToken(ctx, f.dad.ID, sha256.Sum256([]byte("a1")), "phone", t0); err != nil {
		t.Fatal(err)
	}
	if _, err := s.UserByToken(ctx, sha256.Sum256([]byte("a1")), t0.Add(3600e9)); err != nil {
		t.Fatal(err)
	}
	list, err := s.Users(ctx)
	if err != nil {
		t.Fatal(err)
	}
	if len(list) < 2 {
		t.Fatalf("Users: %d rows, want at least 2", len(list))
	}
	byLogin := map[string]UserInfo{}
	for _, ui := range list {
		byLogin[ui.Login] = ui
	}
	a, b := byLogin[f.dad.Login], byLogin[f.mom.Login]
	if a.Devices != 1 || a.LastUsed.IsZero() {
		t.Fatalf("user a: %+v, want 1 device and a last-use time", a)
	}
	if b.Devices != 0 || !b.LastUsed.IsZero() {
		t.Fatalf("user b: %+v, want no devices", b)
	}
}

func TestBackupToErrors(t *testing.T) {
	ctx := context.Background()
	s, _ := openTemp(t)
	dir := t.TempDir()

	// A stale .tmp from a crash is replaced, and the copy still appears.
	path := filepath.Join(dir, "a.db")
	if err := os.WriteFile(path+".tmp", []byte("junk"), 0o600); err != nil {
		t.Fatal(err)
	}
	if err := s.BackupTo(ctx, path); err != nil {
		t.Fatalf("BackupTo over a stale .tmp: %v", err)
	}
	if _, err := os.Stat(path + ".tmp"); !errors.Is(err, os.ErrNotExist) {
		t.Fatalf(".tmp left behind: %v", err)
	}

	// A .tmp that can't be removed (a non-empty directory) stops the backup.
	path = filepath.Join(dir, "b.db")
	if err := os.MkdirAll(filepath.Join(path+".tmp", "x"), 0o700); err != nil {
		t.Fatal(err)
	}
	if err := s.BackupTo(ctx, path); err == nil {
		t.Fatal("BackupTo with an unremovable .tmp: no error")
	}
	if _, err := os.Stat(path); !errors.Is(err, os.ErrNotExist) {
		t.Fatalf("a failed backup left %s: %v", path, err)
	}

	// A missing directory: VACUUM INTO fails, nothing is left.
	path = filepath.Join(dir, "missing", "c.db")
	if err := s.BackupTo(ctx, path); err == nil {
		t.Fatal("BackupTo into a missing directory: no error")
	}

	// A path whose parent is a file: Lstat fails with something other than not-exist.
	file := filepath.Join(dir, "file")
	if err := os.WriteFile(file, nil, 0o600); err != nil {
		t.Fatal(err)
	}
	if err := s.BackupTo(ctx, filepath.Join(file, "d.db")); err == nil {
		t.Fatal("BackupTo under a file: no error")
	}
}

// Failures in the middle of a password change or a token use leave the old
// state: the hash and the devices stay as they were.
func TestUserWritesFailMidway(t *testing.T) {
	ctx := context.Background()
	refuse := func(s *Store, table, op string) {
		t.Helper()
		q := `CREATE TRIGGER refuse_` + table + `_` + op + ` BEFORE ` + op + ` ON ` + table +
			` BEGIN SELECT RAISE(ABORT, 'disk full'); END`
		if _, err := s.DB.Exec(q); err != nil {
			t.Fatal(err)
		}
	}

	f := newFixture(t)
	refuse(f.s, "users", "UPDATE")
	if _, err := f.s.SetPassword(ctx, f.dad.Login, "$argon2id$new", false); err == nil {
		t.Fatal("SetPassword with a refused update: no error")
	}

	f = newFixture(t)
	if err := f.s.CreateToken(ctx, f.dad.ID, sha256.Sum256([]byte("d1")), "phone", t0); err != nil {
		t.Fatal(err)
	}
	refuse(f.s, "tokens", "DELETE")
	if _, err := f.s.SetPassword(ctx, f.dad.Login, "$argon2id$new", true); err == nil {
		t.Fatal("SetPassword with a refused sign-out: no error")
	}
	if _, hash, _ := f.s.UserByLogin(ctx, f.dad.Login); hash == "$argon2id$new" {
		t.Fatal("password changed although the sign-out failed")
	}

	refuse(f.s, "tokens", "UPDATE")
	if _, err := f.s.UserByToken(ctx, sha256.Sum256([]byte("d1")), t0); err == nil {
		t.Fatal("UserByToken with a refused last-use update: no error")
	}

	// The first user of a new household can't be added: no household either.
	f = newFixture(t)
	before := countRows(t, f.s, `SELECT count(*) FROM households`)
	if _, err := f.s.CreateHouseholdWithUser(ctx, "Twins", NewUser{Login: f.dad.Login, DisplayName: "X", PasswordHash: "h"}, t0); !errors.Is(err, ErrLoginTaken) {
		t.Fatalf("taken login: %v, want ErrLoginTaken", err)
	}
	if got := countRows(t, f.s, `SELECT count(*) FROM households`); got != before {
		t.Fatalf("households %d -> %d: the household stayed without its user", before, got)
	}
	refuse(f.s, "households", "INSERT")
	if _, err := f.s.CreateHouseholdWithUser(ctx, "Twins", NewUser{Login: "new", DisplayName: "X", PasswordHash: "h"}, t0); err == nil {
		t.Fatal("refused household insert: no error")
	}
}
