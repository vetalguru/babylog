package events

import (
	"strings"
	"testing"
)

const contactID = "7c3e9a51-2b4d-4f6a-9e8c-1d2f3a4b5c6d"

func contact() Contact {
	return Contact{ID: contactID, Name: "Др. Олена Коваль", Role: "pediatrician", DeviceID: "s26", UpdatedAt: nowMs}
}

func modContact(f func(*Contact)) Contact {
	c := contact()
	f(&c)
	return c
}

func validContacts() []Contact {
	return []Contact{
		contact(),
		modContact(func(c *Contact) {
			c.Phone = sp("+380441234567")
			c.Telegram = sp("dr_olena")
			c.Note = sp("Пн–Пт 9–18")
		}),
		modContact(func(c *Contact) { c.Role = "doctor"; c.Phone = sp("12345") }),
		modContact(func(c *Contact) { c.Role = "nurse"; c.Phone = sp("+" + strings.Repeat("9", 20)) }),
		modContact(func(c *Contact) { c.Role = "other"; c.Telegram = sp("A" + strings.Repeat("b", 31)) }),
		modContact(func(c *Contact) { c.Name = strings.Repeat("я", 64); c.Note = sp(strings.Repeat("я", 500)) }),
		modContact(func(c *Contact) { c.Deleted = true }),
	}
}

type invalidContact struct {
	name  string
	c     Contact
	field string
	msg   string
}

func invalidContacts() []invalidContact {
	const tg = "must be a Telegram username without @: 5 to 32 letters, digits or _, a letter first"
	return []invalidContact{
		{"id", modContact(func(c *Contact) { c.ID = "7C3E9A51-2B4D-4F6A-9E8C-1D2F3A4B5C6D" }), "id", "must be a lower-case UUID"},
		{"empty name", modContact(func(c *Contact) { c.Name = " " }), "name", "must be 1 to 64 characters"},
		{"long name", modContact(func(c *Contact) { c.Name = strings.Repeat("я", 65) }), "name", "must be 1 to 64 characters"},
		{"role", modContact(func(c *Contact) { c.Role = "dentist" }), "role", "must be one of pediatrician, doctor, nurse, other"},
		{"no role", modContact(func(c *Contact) { c.Role = "" }), "role", "must be one of pediatrician, doctor, nurse, other"},
		{"phone with spaces", modContact(func(c *Contact) { c.Phone = sp("+380 44 123 45 67") }), "phone", "must be an optional + and 5 to 20 digits"},
		{"phone too short", modContact(func(c *Contact) { c.Phone = sp("1234") }), "phone", "must be an optional + and 5 to 20 digits"},
		{"phone too long", modContact(func(c *Contact) { c.Phone = sp(strings.Repeat("9", 21)) }), "phone", "must be an optional + and 5 to 20 digits"},
		{"empty phone", modContact(func(c *Contact) { c.Phone = sp("") }), "phone", "must be an optional + and 5 to 20 digits"},
		{"telegram with @", modContact(func(c *Contact) { c.Telegram = sp("@dr_olena") }), "telegram", tg},
		{"telegram short", modContact(func(c *Contact) { c.Telegram = sp("dr_o") }), "telegram", tg},
		{"telegram long", modContact(func(c *Contact) { c.Telegram = sp("a" + strings.Repeat("b", 32)) }), "telegram", tg},
		{"telegram digit first", modContact(func(c *Contact) { c.Telegram = sp("1olena") }), "telegram", tg},
		{"telegram link", modContact(func(c *Contact) { c.Telegram = sp("t.me/dr_olena") }), "telegram", tg},
		{"long note", modContact(func(c *Contact) { c.Note = sp(strings.Repeat("я", 501)) }), "note", "must be at most 500 characters"},
		{"device", modContact(func(c *Contact) { c.DeviceID = strings.Repeat("d", 65) }), "device_id", "must be 1 to 64 characters"},
		{"updated", modContact(func(c *Contact) { c.UpdatedAt = nowMs + day + 1 }), "updated_at", "must be between 2000-01-01 and 24 hours from now"},
	}
}

func TestValidContacts(t *testing.T) {
	for i, c := range validContacts() {
		if err := ValidateContact(c, now); err != nil {
			t.Errorf("case %d: %v", i, err)
		}
	}
}

func TestInvalidContacts(t *testing.T) {
	for _, c := range invalidContacts() {
		t.Run(c.name, func(t *testing.T) {
			err := ValidateContact(c.c, now)
			if err == nil || err.Field != c.field || err.Message != c.msg {
				t.Fatalf("got %v, want %s: %s", err, c.field, c.msg)
			}
		})
	}
}
