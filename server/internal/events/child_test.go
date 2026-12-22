package events

import (
	"strings"
	"testing"
)

func sp(s string) *string { return &s }

func child() Child {
	return Child{ID: kid, Name: "Малыш", DeviceID: "s26", UpdatedAt: nowMs}
}

func modChild(f func(*Child)) Child {
	c := child()
	f(&c)
	return c
}

func validChildren() []Child {
	return []Child{
		child(),
		modChild(func(c *Child) { c.BirthDate = sp("2026-11-30"); c.Sex = sp("female") }),
		modChild(func(c *Child) { c.Sex = sp("male") }),
		modChild(func(c *Child) { c.Name = strings.Repeat("я", 64) }),
		modChild(func(c *Child) { c.BirthDate = sp("2024-02-29") }),
		modChild(func(c *Child) { c.Deleted = true }),
		modChild(func(c *Child) { c.BirthDate = sp("2026-12-23") }), // tomorrow by UTC: a time zone ahead
	}
}

type invalidChild struct {
	name  string
	c     Child
	field string
	msg   string
}

func invalidChildren() []invalidChild {
	return []invalidChild{
		{"id", modChild(func(c *Child) { c.ID = "x" }), "id", "must be a lower-case UUID"},
		{"empty name", modChild(func(c *Child) { c.Name = "  " }), "name", "must be 1 to 64 characters"},
		{"long name", modChild(func(c *Child) { c.Name = strings.Repeat("я", 65) }), "name", "must be 1 to 64 characters"},
		{"date format", modChild(func(c *Child) { c.BirthDate = sp("30.11.2026") }), "birth_date", "must be a date as YYYY-MM-DD"},
		{"no such day", modChild(func(c *Child) { c.BirthDate = sp("2025-02-29") }), "birth_date", "must be a date as YYYY-MM-DD"},
		{"born after tomorrow", modChild(func(c *Child) { c.BirthDate = sp("2026-12-24") }), "birth_date", "must not be in the future"},
		{"sex", modChild(func(c *Child) { c.Sex = sp("other") }), "sex", "must be female or male"},
		{"device", modChild(func(c *Child) { c.DeviceID = "" }), "device_id", "must be 1 to 64 characters"},
		{"updated", modChild(func(c *Child) { c.UpdatedAt = 1 }), "updated_at", "must be between 2000-01-01 and 24 hours from now"},
	}
}

func TestValidChildren(t *testing.T) {
	for i, c := range validChildren() {
		if err := ValidateChild(c, now); err != nil {
			t.Errorf("case %d: %v", i, err)
		}
	}
}

func TestInvalidChildren(t *testing.T) {
	for _, c := range invalidChildren() {
		t.Run(c.name, func(t *testing.T) {
			err := ValidateChild(c.c, now)
			if err == nil || err.Field != c.field || err.Message != c.msg {
				t.Fatalf("got %v, want %s: %s", err, c.field, c.msg)
			}
		})
	}
}
