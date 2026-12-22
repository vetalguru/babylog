package httpapi

import (
	"context"
	"encoding/json"
	"fmt"
	"net/http"
	"os"
	"strings"
	"testing"

	"github.com/vetalguru/babylog/server/internal/auth"
	"github.com/vetalguru/babylog/server/internal/store"
)

func tokenFor(t *testing.T, st *store.Store, u store.User) string {
	t.Helper()
	tok, sum, err := auth.NewToken()
	if err != nil {
		t.Fatal(err)
	}
	if err := st.CreateToken(context.Background(), u.ID, sum, "phone", fixedNow()); err != nil {
		t.Fatal(err)
	}
	return tok
}

func syncCall(t *testing.T, url, tok, body string) (int, string) {
	t.Helper()
	req, _ := http.NewRequest(http.MethodPost, url+"/api/v1/sync", strings.NewReader(body))
	req.Header.Set("Content-Type", "application/json")
	if tok != "" {
		req.Header.Set("Authorization", "Bearer "+tok)
	}
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer resp.Body.Close()
	var b strings.Builder
	buf := make([]byte, 1<<16)
	for {
		n, err := resp.Body.Read(buf)
		b.Write(buf[:n])
		if err != nil {
			break
		}
	}
	return resp.StatusCode, b.String()
}

const (
	kidJSON  = `{"id":"5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f","name":"Малыш","birth_date":"2026-11-30","device_id":"s26","updated_at":1797969600000,"deleted":false}`
	feedJSON = `{"id":"0b8a4c52-3e1f-4f7a-9d2e-1c5b6a7d8e9f","child_id":"5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f","type":"feeding","started_at":1797966000000,"ended_at":null,"payload":{"kind":"breast","side":"left"},"device_id":"s26","updated_at":1797969600000,"deleted":false}`
)

func TestSyncEndToEnd(t *testing.T) {
	srv, st := newServerDeps(t)
	dad := seedUser(t, st)
	mom, err := st.CreateUser(context.Background(), store.NewUser{HouseholdID: dad.HouseholdID, Login: "mom", DisplayName: "Mom", PasswordHash: "h"}, fixedNow())
	if err != nil {
		t.Fatal(err)
	}
	dadTok, momTok := tokenFor(t, st, dad), tokenFor(t, st, mom)

	code, body := syncCall(t, srv.URL, dadTok, `{"since":0,"children":[`+kidJSON+`],"events":[`+feedJSON+`]}`)
	want := `{"cursor":2,"more":false,"children":[` +
		`{"id":"5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f","name":"Малыш","birth_date":"2026-11-30","device_id":"s26","updated_at":1797969600000,"deleted":false,"server_seq":1}` +
		`],"events":[` +
		`{"id":"0b8a4c52-3e1f-4f7a-9d2e-1c5b6a7d8e9f","child_id":"5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f","type":"feeding","started_at":1797966000000,"ended_at":null,"payload":{"kind":"breast","side":"left"},"device_id":"s26","updated_at":1797969600000,"deleted":false,"author_user_id":1,"server_seq":2}` +
		`],"contacts":[],"photos":[]}` + "\n"
	if code != 200 || body != want {
		t.Fatalf("dad's push\n got %d %s\nwant 200 %s", code, body, want)
	}

	// Mom's phone gets exactly the same records.
	code, body = syncCall(t, srv.URL, momTok, `{"since":0,"children":[],"events":[]}`)
	if code != 200 || body != want {
		t.Fatalf("mom's pull\n got %d %s", code, body)
	}

	// Mom stops the feeding; she may send back the read-only fields she got.
	stop := strings.Replace(strings.Replace(feedJSON, `"ended_at":null`, `"ended_at":1797967200000`, 1),
		`"device_id":"s26","updated_at":1797969600000,"deleted":false}`,
		`"device_id":"s22","updated_at":1797969660000,"deleted":false,"author_user_id":1,"server_seq":2}`, 1)
	code, body = syncCall(t, srv.URL, momTok, `{"since":2,"children":[],"events":[`+stop+`]}`)
	want = `{"cursor":3,"more":false,"children":[],"events":[` +
		`{"id":"0b8a4c52-3e1f-4f7a-9d2e-1c5b6a7d8e9f","child_id":"5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f","type":"feeding","started_at":1797966000000,"ended_at":1797967200000,"payload":{"kind":"breast","side":"left"},"device_id":"s22","updated_at":1797969660000,"deleted":false,"author_user_id":2,"server_seq":3}` +
		`],"contacts":[],"photos":[]}` + "\n"
	if code != 200 || body != want {
		t.Fatalf("mom's stop\n got %d %s\nwant 200 %s", code, body, want)
	}
}

const contactJSON = `{"id":"7c3e9a51-2b4d-4f6a-9e8c-1d2f3a4b5c6d","name":"Др. Олена","role":"pediatrician","phone":"+380441234567","telegram":"dr_olena","device_id":"s26","updated_at":1797969600000,"deleted":false}`

func TestSyncContactsRoundTrip(t *testing.T) {
	srv, st := newServerDeps(t)
	dad := seedUser(t, st)
	mom, err := st.CreateUser(context.Background(), store.NewUser{HouseholdID: dad.HouseholdID, Login: "mom", DisplayName: "Mom", PasswordHash: "h"}, fixedNow())
	if err != nil {
		t.Fatal(err)
	}
	code, body := syncCall(t, srv.URL, tokenFor(t, st, dad), `{"since":0,"children":[],"events":[],"contacts":[`+contactJSON+`]}`)
	want := `{"cursor":1,"more":false,"children":[],"events":[],"contacts":[` +
		`{"id":"7c3e9a51-2b4d-4f6a-9e8c-1d2f3a4b5c6d","name":"Др. Олена","role":"pediatrician","phone":"+380441234567","telegram":"dr_olena","device_id":"s26","updated_at":1797969600000,"deleted":false,"server_seq":1}` +
		`],"photos":[]}` + "\n"
	if code != 200 || body != want {
		t.Fatalf("push\n got %d %s\nwant 200 %s", code, body, want)
	}
	// An app that does not know contacts yet leaves the field out.
	code, body = syncCall(t, srv.URL, tokenFor(t, st, mom), `{"since":0,"children":[],"events":[]}`)
	if code != 200 || body != want {
		t.Fatalf("pull\n got %d %s", code, body)
	}
}

func TestSyncRefused(t *testing.T) {
	srv, st := newServerDeps(t)
	u := seedUser(t, st)
	tok := tokenFor(t, st, u)
	badFeed := strings.Replace(feedJSON, `{"kind":"breast","side":"left"}`, `{"kind":"formula","amount_ml":900}`, 1)
	orphan := strings.Replace(feedJSON, `"child_id":"5f6e7d8c`, `"child_id":"aaaaaaaa`, 1)
	many := `{"since":0,"children":[],"events":[` + strings.TrimSuffix(strings.Repeat(feedJSON+",", 1001), ",") + `]}`
	cases := []struct {
		name, tok, body string
		code            int
		want            string
	}{
		{"no token", "", `{"since":0,"children":[],"events":[]}`, 401,
			`{"error":"unauthorized","message":"missing or unknown token"}`},
		{"no since", tok, `{"children":[],"events":[]}`, 422,
			`{"error":"invalid_field","field":"since","message":"is required"}`},
		{"negative since", tok, `{"since":-1,"children":[],"events":[]}`, 422,
			`{"error":"invalid_field","field":"since","message":"must be 0 or more"}`},
		{"no events", tok, `{"since":0,"children":[]}`, 422,
			`{"error":"invalid_field","field":"events","message":"is required"}`},
		{"no children", tok, `{"since":0,"events":[]}`, 422,
			`{"error":"invalid_field","field":"children","message":"is required"}`},
		{"too many", tok, many, 422,
			`{"error":"invalid_field","field":"events","message":"must have at most 1000 items"}`},
		{"bad payload", tok, `{"since":0,"children":[` + kidJSON + `],"events":[` + feedJSON + `,` + badFeed + `]}`, 422,
			`{"error":"invalid_field","field":"events[1].payload.amount_ml","message":"must be 1 to 500"}`},
		{"bad child", tok, `{"since":0,"children":[` + strings.Replace(kidJSON, `"Малыш"`, `""`, 1) + `],"events":[]}`, 422,
			`{"error":"invalid_field","field":"children[0].name","message":"must be 1 to 64 characters"}`},
		{"unknown child", tok, `{"since":0,"children":[],"events":[` + orphan + `]}`, 422,
			`{"error":"invalid_field","field":"events[0].child_id","message":"is not a child of this household"}`},
		{"bad contact", tok, `{"since":0,"children":[],"events":[],"contacts":[` + strings.Replace(contactJSON, `"+380441234567"`, `"+380 44"`, 1) + `]}`, 422,
			`{"error":"invalid_field","field":"contacts[0].phone","message":"must be an optional + and 5 to 20 digits"}`},
		{"too many contacts", tok, `{"since":0,"children":[],"events":[],"contacts":[` + strings.TrimSuffix(strings.Repeat(contactJSON+",", 1001), ",") + `]}`, 422,
			`{"error":"invalid_field","field":"contacts","message":"must have at most 1000 items"}`},
		{"unknown key", tok, `{"since":0,"children":[],"events":[],"x":1}`, 400,
			`{"error":"bad_json","message":"json: unknown field \"x\""}`},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			code, body := syncCall(t, srv.URL, c.tok, c.body)
			if code != c.code || body != c.want+"\n" {
				t.Fatalf("got %d %s\nwant %d %s", code, body, c.code, c.want)
			}
		})
	}
	// Nothing was stored by any refused sync.
	var n int
	_ = st.DB.QueryRow(`SELECT (SELECT count(*) FROM children) + (SELECT count(*) FROM events) + (SELECT count(*) FROM contacts)`).Scan(&n)
	if n != 0 {
		t.Fatalf("%d records stored after refused syncs", n)
	}
}

// Every valid event of the shared vectors is stored and comes back as sent:
// the database accepts all that the rules accept (types, moments, payloads).
func TestSyncStoresEveryValidVector(t *testing.T) {
	raw, err := os.ReadFile("../../../api/testdata/validation.json")
	if err != nil {
		t.Fatal(err)
	}
	var vectors struct {
		Events struct {
			Valid []map[string]any `json:"valid"`
		} `json:"events"`
	}
	if err := json.Unmarshal(raw, &vectors); err != nil {
		t.Fatal(err)
	}
	valid := vectors.Events.Valid
	sent := make([]string, 0, len(valid))
	types := map[string]bool{}
	for i, e := range valid {
		e["id"] = fmt.Sprintf("00000000-0000-4000-8000-%012d", i+1)
		types[e["type"].(string)] = true
		b, err := json.Marshal(e)
		if err != nil {
			t.Fatal(err)
		}
		sent = append(sent, string(b))
	}
	if len(types) != 6 {
		t.Fatalf("the vectors cover %d types, want all 6", len(types))
	}

	srv, st := newServerDeps(t)
	tok := tokenFor(t, st, seedUser(t, st))
	code, body := syncCall(t, srv.URL, tok, `{"since":0,"children":[`+kidJSON+`],"events":[`+strings.Join(sent, ",")+`]}`)
	if code != 200 {
		t.Fatalf("push: %d %s", code, body)
	}
	var got struct {
		Events []map[string]any `json:"events"`
	}
	if err := json.Unmarshal([]byte(body), &got); err != nil {
		t.Fatal(err)
	}
	if len(got.Events) != len(valid) {
		t.Fatalf("%d events back, want %d", len(got.Events), len(valid))
	}
	byID := map[string]map[string]any{}
	for _, e := range got.Events {
		byID[e["id"].(string)] = e
	}
	for _, want := range valid {
		e := byID[want["id"].(string)]
		if e == nil {
			t.Fatalf("event %v not stored", want["id"])
		}
		for _, k := range []string{"type", "started_at", "ended_at", "payload", "deleted"} {
			if fmt.Sprint(e[k]) != fmt.Sprint(want[k]) {
				t.Errorf("%v %s: got %v, want %v", want["id"], k, e[k], want[k])
			}
		}
	}
}
