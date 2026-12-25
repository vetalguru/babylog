package events

import (
	"encoding/json"
	"strings"
	"testing"
	"time"
)

var now = time.Date(2026, 12, 22, 20, 0, 0, 0, time.UTC)

const (
	nowMs = int64(1797969600000) // now in unix ms
	hour  = int64(3600_000)
	id1   = "0b8a4c52-3e1f-4f7a-9d2e-1c5b6a7d8e9f"
	kid   = "5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f"
)

func ev(typ string, start int64, end *int64, payload string) Event {
	return Event{
		ID: id1, ChildID: kid, Type: typ, StartedAt: start, EndedAt: end,
		Payload: json.RawMessage(payload), DeviceID: "s26", UpdatedAt: nowMs,
	}
}

func p(v int64) *int64 { return &v }

func TestNowConstant(t *testing.T) {
	if now.UnixMilli() != nowMs {
		t.Fatalf("nowMs is %d, want %d", nowMs, now.UnixMilli())
	}
}

func validEvents() []Event {
	s := nowMs - 2*hour
	return []Event{
		ev("feeding", s, nil, `{"kind":"breast","side":"left"}`),
		ev("feeding", s, p(s+20*60_000), `{"kind":"breast","side":"both"}`),
		ev("feeding", s, p(s), `{"kind":"bottle_breastmilk","amount_ml":1}`),
		ev("feeding", s, p(s), `{"kind":"formula","amount_ml":500}`),
		ev("feeding", s, p(s+600_000), `{"kind":"solid"}`),
		ev("sleep", s, nil, `{}`),
		ev("sleep", s, p(s+24*hour), `{}`),
		ev("walk", s, p(s+hour), `{}`),
		ev("diaper", s, p(s), `{"wet":true,"dirty":false}`),
		ev("diaper", s, p(s), `{"wet":false,"dirty":true,"color":"yellow"}`),
		ev("health", s, p(s), `{"kind":"rash"}`),
		ev("health", s, p(s), `{"kind":"fever","temperature_c":38.4,"note":"после прививки"}`),
		ev("health", s, p(s), `{"kind":"other","temperature_c":34.0,"note":"`+strings.Repeat("я", 2000)+`"}`),
		ev("health", s, p(s), `{"kind":"fever","temperature_c":43}`),
		ev("health", s, p(s), `{"kind":"temperature","temperature_c":36.6}`),
		ev("growth", s, p(s), `{"weight_g":3450,"length_mm":525,"head_mm":350}`),
		ev("growth", s, p(s), `{"weight_g":300}`),
		ev("growth", s, p(s), `{"length_mm":1300}`),
		ev("growth", s, p(s), `{"head_mm":200,"weight_g":30000}`),
		ev("vaccine", s, p(s), `{"name":"Гексаксим"}`),
		ev("vaccine", s, p(s), `{"name":"BCG","dose":1,"note":"left shoulder"}`),
		ev("medicine", s, p(s), `{"name":"Аквадетрим"}`),
		ev("medicine", s, p(s), `{"name":"Vitamin D","amount":"1 drop","note":"with the morning feeding"}`),
		ev("medicine", s, p(s), `{"name":"Paracetamol","amount":"`+strings.Repeat("я", 32)+`"}`),
		ev("pumping", s, p(s), `{"amount_ml":90}`),
		ev("pumping", s, p(s), `{"amount_ml":1,"side":"left"}`),
		ev("pumping", s, p(s), `{"amount_ml":500,"side":"both"}`),
		ev("feeding", s, p(s), `{"kind":"solid","food":"Кабачок"}`),
		ev("feeding", s, p(s), `{"kind":"solid","food":"`+strings.Repeat("я", 64)+`"}`),
		ev("vaccine", s, p(s), `{"name":"`+strings.Repeat("я", 64)+`","dose":10}`),
		// The earliest accepted time.
		ev("sleep", 946684800000, nil, `{}`),
		// Up to 24 hours in the future: a phone clock can run ahead.
		ev("diaper", nowMs+24*hour, p(nowMs+24*hour), `{"wet":true,"dirty":true}`),
	}
}

func TestValidEvents(t *testing.T) {
	s := nowMs - 2*hour
	for i, e := range validEvents() {
		if err := Validate(e, now); err != nil {
			t.Errorf("case %d (%s %s): %v", i, e.Type, e.Payload, err)
		}
	}
	// A deleted event is checked like any other.
	d := ev("sleep", s, nil, `{}`)
	d.Deleted = true
	if err := Validate(d, now); err != nil {
		t.Errorf("deleted: %v", err)
	}
}

type invalidEvent struct {
	name  string
	e     Event
	field string
	msg   string
}

func invalidEvents() []invalidEvent {
	s := nowMs - 2*hour
	type tc = invalidEvent
	mod := func(f func(*Event)) Event {
		e := ev("sleep", s, nil, `{}`)
		f(&e)
		return e
	}
	return []tc{
		{"upper-case id", mod(func(e *Event) { e.ID = strings.ToUpper(id1) }), "id", "must be a lower-case UUID"},
		{"short id", mod(func(e *Event) { e.ID = "0b8a4c52" }), "id", "must be a lower-case UUID"},
		{"bad child", mod(func(e *Event) { e.ChildID = "" }), "child_id", "must be a lower-case UUID"},
		{"type", mod(func(e *Event) { e.Type = "bath" }), "type", "must be one of feeding, sleep, diaper, walk, health, growth, vaccine, medicine, pumping"},
		{"start too old", mod(func(e *Event) { e.StartedAt = 946684799999 }), "started_at", "must be between 2000-01-01 and 24 hours from now"},
		{"start future", mod(func(e *Event) { e.StartedAt = nowMs + 24*hour + 1 }), "started_at", "must be between 2000-01-01 and 24 hours from now"},
		{"end before start", mod(func(e *Event) { e.EndedAt = p(s - 1) }), "ended_at", "must not be before started_at"},
		{"longer than a day", mod(func(e *Event) { e.EndedAt = p(s + 24*hour + 1) }), "ended_at", "must be at most 24 hours after started_at"},
		{"end future", mod(func(e *Event) { e.StartedAt = nowMs; e.EndedAt = p(nowMs + 24*hour + 1) }), "ended_at", "must not be more than 24 hours from now"},
		{"no device", mod(func(e *Event) { e.DeviceID = "" }), "device_id", "must be 1 to 64 characters"},
		{"long device", mod(func(e *Event) { e.DeviceID = strings.Repeat("я", 65) }), "device_id", "must be 1 to 64 characters"},
		{"updated old", mod(func(e *Event) { e.UpdatedAt = 0 }), "updated_at", "must be between 2000-01-01 and 24 hours from now"},
		{"updated future", mod(func(e *Event) { e.UpdatedAt = nowMs + 24*hour + 1 }), "updated_at", "must be between 2000-01-01 and 24 hours from now"},

		{"payload null", ev("sleep", s, nil, `null`), "payload", "must be a JSON object"},
		{"payload array", ev("sleep", s, nil, `[]`), "payload", "must be a JSON object"},
		{"payload missing", ev("sleep", s, nil, ``), "payload", "must be a JSON object"},
		{"sleep with key", ev("sleep", s, nil, `{"kind":"nap"}`), "payload.kind", "unknown field"},
		{"walk with key", ev("walk", s, nil, `{"stroller":true}`), "payload.stroller", "unknown field"},

		{"feeding no kind", ev("feeding", s, nil, `{}`), "payload.kind", "must be one of breast, bottle_breastmilk, formula, solid"},
		{"feeding bad kind", ev("feeding", s, nil, `{"kind":"juice"}`), "payload.kind", "must be one of breast, bottle_breastmilk, formula, solid"},
		{"feeding kind number", ev("feeding", s, nil, `{"kind":1}`), "payload.kind", "must be a string"},
		{"breast no side", ev("feeding", s, nil, `{"kind":"breast"}`), "payload.side", "is required for breast"},
		{"breast bad side", ev("feeding", s, nil, `{"kind":"breast","side":"middle"}`), "payload.side", "must be one of left, right, both"},
		{"breast with ml", ev("feeding", s, nil, `{"kind":"breast","side":"left","amount_ml":60}`), "payload.amount_ml", "is only for bottle_breastmilk and formula"},
		{"bottle no ml", ev("feeding", s, p(s), `{"kind":"formula"}`), "payload.amount_ml", "is required for bottle_breastmilk and formula"},
		{"bottle 0 ml", ev("feeding", s, p(s), `{"kind":"formula","amount_ml":0}`), "payload.amount_ml", "must be 1 to 500"},
		{"bottle 501 ml", ev("feeding", s, p(s), `{"kind":"bottle_breastmilk","amount_ml":501}`), "payload.amount_ml", "must be 1 to 500"},
		{"bottle fractional ml", ev("feeding", s, p(s), `{"kind":"formula","amount_ml":60.5}`), "payload.amount_ml", "must be an integer"},
		{"bottle ml string", ev("feeding", s, p(s), `{"kind":"formula","amount_ml":"60"}`), "payload.amount_ml", "must be an integer"},
		{"bottle with side", ev("feeding", s, p(s), `{"kind":"formula","amount_ml":60,"side":"left"}`), "payload.side", "is only for breast"},
		{"solid with ml", ev("feeding", s, p(s), `{"kind":"solid","amount_ml":60}`), "payload.amount_ml", "is only for bottle_breastmilk and formula"},
		{"feeding unknown", ev("feeding", s, nil, `{"kind":"breast","side":"left","x":1}`), "payload.x", "unknown field"},

		{"diaper running", ev("diaper", s, nil, `{"wet":true,"dirty":false}`), "ended_at", "must equal started_at"},
		{"diaper span", ev("diaper", s, p(s+1), `{"wet":true,"dirty":false}`), "ended_at", "must equal started_at"},
		{"diaper none", ev("diaper", s, p(s), `{"wet":false,"dirty":false}`), "payload", "at least one of wet and dirty must be true"},
		{"diaper no wet", ev("diaper", s, p(s), `{"dirty":true}`), "payload.wet", "is required"},
		{"diaper no dirty", ev("diaper", s, p(s), `{"wet":true}`), "payload.dirty", "is required"},
		{"diaper wet string", ev("diaper", s, p(s), `{"wet":"yes","dirty":true}`), "payload.wet", "must be a boolean"},
		{"diaper color", ev("diaper", s, p(s), `{"wet":true,"dirty":true,"color":"blue"}`), "payload.color", "must be one of yellow, green, brown, black, red, white, gray, orange"},

		{"health running", ev("health", s, nil, `{"kind":"rash"}`), "ended_at", "must equal started_at"},
		{"growth running", ev("growth", s, nil, `{"weight_g":3450}`), "ended_at", "must equal started_at"},
		{"growth empty", ev("growth", s, p(s), `{}`), "payload", "at least one of weight_g, length_mm and head_mm is required"},
		{"growth light", ev("growth", s, p(s), `{"weight_g":299}`), "payload.weight_g", "must be 300 to 30000"},
		{"growth heavy", ev("growth", s, p(s), `{"weight_g":30001}`), "payload.weight_g", "must be 300 to 30000"},
		{"growth kg", ev("growth", s, p(s), `{"weight_g":3.45}`), "payload.weight_g", "must be an integer"},
		{"growth short", ev("growth", s, p(s), `{"length_mm":299}`), "payload.length_mm", "must be 300 to 1300"},
		{"growth tall", ev("growth", s, p(s), `{"length_mm":1301}`), "payload.length_mm", "must be 300 to 1300"},
		{"growth head small", ev("growth", s, p(s), `{"weight_g":3450,"head_mm":199}`), "payload.head_mm", "must be 200 to 600"},
		{"growth head big", ev("growth", s, p(s), `{"head_mm":601}`), "payload.head_mm", "must be 200 to 600"},
		{"medicine running", ev("medicine", s, nil, `{"name":"D3"}`), "ended_at", "must equal started_at"},
		{"medicine no name", ev("medicine", s, p(s), `{"amount":"1 drop"}`), "payload.name", "is required"},
		{"medicine blank name", ev("medicine", s, p(s), `{"name":" "}`), "payload.name", "must be 1 to 64 characters, without spaces at the ends"},
		{"medicine empty amount", ev("medicine", s, p(s), `{"name":"D3","amount":""}`), "payload.amount", "must be 1 to 32 characters, without spaces at the ends"},
		{"medicine padded amount", ev("medicine", s, p(s), `{"name":"D3","amount":"1 drop "}`), "payload.amount", "must be 1 to 32 characters, without spaces at the ends"},
		{"medicine long amount", ev("medicine", s, p(s), `{"name":"D3","amount":"`+strings.Repeat("я", 33)+`"}`), "payload.amount", "must be 1 to 32 characters, without spaces at the ends"},
		{"medicine amount number", ev("medicine", s, p(s), `{"name":"D3","amount":1}`), "payload.amount", "must be a string"},
		{"medicine long note", ev("medicine", s, p(s), `{"name":"D3","note":"`+strings.Repeat("я", 2001)+`"}`), "payload.note", "must be at most 2000 characters"},
		{"medicine unknown", ev("medicine", s, p(s), `{"name":"D3","dose":1}`), "payload.dose", "unknown field"},
		{"pumping running", ev("pumping", s, nil, `{"amount_ml":90}`), "ended_at", "must equal started_at"},
		{"pumping no amount", ev("pumping", s, p(s), `{"side":"left"}`), "payload.amount_ml", "is required"},
		{"pumping zero", ev("pumping", s, p(s), `{"amount_ml":0}`), "payload.amount_ml", "must be 1 to 500"},
		{"pumping too much", ev("pumping", s, p(s), `{"amount_ml":501}`), "payload.amount_ml", "must be 1 to 500"},
		{"pumping fraction", ev("pumping", s, p(s), `{"amount_ml":90.5}`), "payload.amount_ml", "must be an integer"},
		{"pumping side", ev("pumping", s, p(s), `{"amount_ml":90,"side":"up"}`), "payload.side", "must be one of left, right, both"},
		{"pumping unknown", ev("pumping", s, p(s), `{"amount_ml":90,"note":"x"}`), "payload.note", "unknown field"},
		{"food on formula", ev("feeding", s, p(s), `{"kind":"formula","amount_ml":90,"food":"x"}`), "payload.food", "is only for solid"},
		{"food empty", ev("feeding", s, p(s), `{"kind":"solid","food":""}`), "payload.food", "must be 1 to 64 characters, without spaces at the ends"},
		{"food padded", ev("feeding", s, p(s), `{"kind":"solid","food":" Кабачок"}`), "payload.food", "must be 1 to 64 characters, without spaces at the ends"},
		{"food long", ev("feeding", s, p(s), `{"kind":"solid","food":"`+strings.Repeat("я", 65)+`"}`), "payload.food", "must be 1 to 64 characters, without spaces at the ends"},
		{"food number", ev("feeding", s, p(s), `{"kind":"solid","food":1}`), "payload.food", "must be a string"},
		{"vaccine running", ev("vaccine", s, nil, `{"name":"BCG"}`), "ended_at", "must equal started_at"},
		{"vaccine no name", ev("vaccine", s, p(s), `{"dose":1}`), "payload.name", "is required"},
		{"vaccine empty name", ev("vaccine", s, p(s), `{"name":""}`), "payload.name", "must be 1 to 64 characters, without spaces at the ends"},
		{"vaccine blank name", ev("vaccine", s, p(s), `{"name":"  "}`), "payload.name", "must be 1 to 64 characters, without spaces at the ends"},
		{"vaccine padded name", ev("vaccine", s, p(s), `{"name":" BCG"}`), "payload.name", "must be 1 to 64 characters, without spaces at the ends"},
		{"vaccine long name", ev("vaccine", s, p(s), `{"name":"`+strings.Repeat("я", 65)+`"}`), "payload.name", "must be 1 to 64 characters, without spaces at the ends"},
		{"vaccine name number", ev("vaccine", s, p(s), `{"name":5}`), "payload.name", "must be a string"},
		{"vaccine dose 0", ev("vaccine", s, p(s), `{"name":"BCG","dose":0}`), "payload.dose", "must be 1 to 10"},
		{"vaccine dose 11", ev("vaccine", s, p(s), `{"name":"BCG","dose":11}`), "payload.dose", "must be 1 to 10"},
		{"vaccine dose text", ev("vaccine", s, p(s), `{"name":"BCG","dose":"1"}`), "payload.dose", "must be an integer"},
		{"vaccine long note", ev("vaccine", s, p(s), `{"name":"BCG","note":"`+strings.Repeat("я", 2001)+`"}`), "payload.note", "must be at most 2000 characters"},
		{"vaccine unknown", ev("vaccine", s, p(s), `{"name":"BCG","date":"2026-12-22"}`), "payload.date", "unknown field"},
		{"growth unknown", ev("growth", s, p(s), `{"weight_kg":3}`), "payload.weight_kg", "unknown field"},
		{"health kind", ev("health", s, p(s), `{"kind":"headache"}`), "payload.kind", "must be one of rash, fever, vomiting, cough, temperature, other"},
		{"health no kind", ev("health", s, p(s), `{"note":"x"}`), "payload.kind", "must be one of rash, fever, vomiting, cough, temperature, other"},
		{"temp low", ev("health", s, p(s), `{"kind":"fever","temperature_c":33.9}`), "payload.temperature_c", "must be 34.0 to 43.0"},
		{"temp high", ev("health", s, p(s), `{"kind":"fever","temperature_c":43.1}`), "payload.temperature_c", "must be 34.0 to 43.0"},
		{"temp string", ev("health", s, p(s), `{"kind":"fever","temperature_c":"38"}`), "payload.temperature_c", "must be a number"},
		{"measurement without number", ev("health", s, p(s), `{"kind":"temperature"}`), "payload.temperature_c", "is required for a temperature"},
		{"note long", ev("health", s, p(s), `{"kind":"other","note":"`+strings.Repeat("я", 2001)+`"}`), "payload.note", "must be at most 2000 characters"},
	}
}

func TestInvalidEvents(t *testing.T) {
	for _, c := range invalidEvents() {
		t.Run(c.name, func(t *testing.T) {
			err := Validate(c.e, now)
			if err == nil {
				t.Fatalf("no error, want %s: %s", c.field, c.msg)
			}
			if err.Field != c.field || err.Message != c.msg {
				t.Fatalf("got %s: %s\nwant %s: %s", err.Field, err.Message, c.field, c.msg)
			}
		})
	}
}

func TestFieldErrorString(t *testing.T) {
	e := &FieldError{Field: "payload.amount_ml", Message: "must be 1 to 500"}
	if e.Error() != "payload.amount_ml: must be 1 to 500" {
		t.Fatalf("got %q", e.Error())
	}
	if got := e.Prefix("events[3]"); got.Field != "events[3].payload.amount_ml" || got.Message != e.Message {
		t.Fatalf("Prefix = %+v", got)
	}
	whole := &FieldError{Message: "must be a JSON object"}
	if got := whole.Prefix("payload"); got.Field != "payload" {
		t.Fatalf("Prefix of an empty field = %q, want payload", got.Field)
	}
}
