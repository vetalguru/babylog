package events

import (
	"strings"
	"testing"
)

func sp(s string) *string { return &s }

func child() Child {
	return Child{ID: kid, Name: "Малыш", DeviceID: "s26", UpdatedAt: nowMs}
}

func TestValidChildren(t *testing.T) {
	cases := []func(*Child){
		func(c *Child) {},
		func(c *Child) { c.BirthDate = sp("2026-11-30"); c.Sex = sp("female") },
		func(c *Child) { c.Sex = sp("male") },
		func(c *Child) { c.Name = strings.Repeat("я", 64) },
		func(c *Child) { c.BirthDate = sp("2024-02-29") },
		func(c *Child) { c.Deleted = true },
		func(c *Child) { c.BirthDate = sp("2026-12-23") }, // tomorrow by UTC: a time zone ahead
	}
	for i, f := range cases {
		c := child()
		f(&c)
		if err := ValidateChild(c, now); err != nil {
			t.Errorf("case %d: %v", i, err)
		}
	}
}

func TestInvalidChildren(t *testing.T) {
	cases := []struct {
		name  string
		f     func(*Child)
		field string
		msg   string
	}{
		{"id", func(c *Child) { c.ID = "x" }, "id", "must be a lower-case UUID"},
		{"empty name", func(c *Child) { c.Name = "  " }, "name", "must be 1 to 64 characters"},
		{"long name", func(c *Child) { c.Name = strings.Repeat("я", 65) }, "name", "must be 1 to 64 characters"},
		{"date format", func(c *Child) { c.BirthDate = sp("30.11.2026") }, "birth_date", "must be a date as YYYY-MM-DD"},
		{"no such day", func(c *Child) { c.BirthDate = sp("2025-02-29") }, "birth_date", "must be a date as YYYY-MM-DD"},
		{"born after tomorrow", func(c *Child) { c.BirthDate = sp("2026-12-24") }, "birth_date", "must not be in the future"},
		{"sex", func(c *Child) { c.Sex = sp("other") }, "sex", "must be female or male"},
		{"device", func(c *Child) { c.DeviceID = "" }, "device_id", "must be 1 to 64 characters"},
		{"updated", func(c *Child) { c.UpdatedAt = 1 }, "updated_at", "must be between 2000-01-01 and 24 hours from now"},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			ch := child()
			c.f(&ch)
			err := ValidateChild(ch, now)
			if err == nil || err.Field != c.field || err.Message != c.msg {
				t.Fatalf("got %v, want %s: %s", err, c.field, c.msg)
			}
		})
	}
}
