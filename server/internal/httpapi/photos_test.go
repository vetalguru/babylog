package httpapi

import (
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/hex"
	"fmt"
	"io"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/vetalguru/babylog/server/internal/buildinfo"
	"github.com/vetalguru/babylog/server/internal/store"
)

const photoID = "5d1f6c2a-8b3e-4a7f-9c0d-2e4f6a8b0c1d"

// A tiny JPEG-looking body: the server checks the magic, size and sha256,
// not the picture.
var jpeg = append([]byte{0xFF, 0xD8, 0xFF, 0xE0}, []byte("babylog test photo")...)

func sum(b []byte) string {
	s := sha256.Sum256(b)
	return hex.EncodeToString(s[:])
}

func photoJSON(sha string, size int, device string, updated int64, extra string) string {
	return fmt.Sprintf(`{"id":%q,"event_id":"0b8a4c52-3e1f-4f7a-9d2e-1c5b6a7d8e9f","taken_at":1797966000000,"problem":false%s,"sha256":%q,"size":%d,"device_id":%q,"updated_at":%d,"deleted":false}`,
		photoID, extra, sha, size, device, updated)
}

type photoServer struct {
	url, dir string
	st       *store.Store
	dad, mom string
}

func newPhotoServer(t *testing.T) photoServer {
	t.Helper()
	st, err := store.Open(context.Background(), filepath.Join(t.TempDir(), "babylog.db"))
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { st.Close() })
	dir := filepath.Join(t.TempDir(), "photos")
	srv := httptest.NewServer(NewHandler(buildinfo.Info{}, slog.New(slog.DiscardHandler), st, fixedNow, WithPhotoDir(dir)))
	t.Cleanup(srv.Close)
	dad := seedUser(t, st)
	mom, err := st.CreateUser(context.Background(), store.NewUser{HouseholdID: dad.HouseholdID, Login: "mom", DisplayName: "Mom", PasswordHash: "h"}, fixedNow())
	if err != nil {
		t.Fatal(err)
	}
	ps := photoServer{url: srv.URL, dir: dir, st: st, dad: tokenFor(t, st, dad), mom: tokenFor(t, st, mom)}
	if code, body := syncCall(t, ps.url, ps.dad, `{"since":0,"children":[`+kidJSON+`],"events":[`+feedJSON+`]}`); code != 200 {
		t.Fatalf("seed %d %s", code, body)
	}
	return ps
}

func call(t *testing.T, method, url, tok string, body []byte, hdr ...string) (int, http.Header, []byte) {
	t.Helper()
	req, _ := http.NewRequest(method, url, bytes.NewReader(body))
	if tok != "" {
		req.Header.Set("Authorization", "Bearer "+tok)
	}
	for i := 0; i+1 < len(hdr); i += 2 {
		req.Header.Set(hdr[i], hdr[i+1])
	}
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer resp.Body.Close()
	b, _ := io.ReadAll(resp.Body)
	return resp.StatusCode, resp.Header, b
}

func fileURL(base string) string { return base + "/api/v1/photos/" + photoID + "/file" }

func TestPhotoUploadAndDownload(t *testing.T) {
	ps := newPhotoServer(t)

	// The record goes first, without the file.
	code, body := syncCall(t, ps.url, ps.dad, `{"since":2,"children":[],"events":[],"photos":[`+photoJSON(sum(jpeg), len(jpeg), "s26", 1797969600000, "")+`]}`)
	want := `{"cursor":3,"more":false,"children":[],"events":[],"contacts":[],"photos":[` +
		strings.TrimSuffix(photoJSON(sum(jpeg), len(jpeg), "s26", 1797969600000, ""), "}") + `,"uploaded":false,"server_seq":3}]}` + "\n"
	if code != 200 || body != want {
		t.Fatalf("record\n got %d %s\nwant 200 %s", code, body, want)
	}

	// Before the upload the file is not there.
	if code, _, b := call(t, "GET", fileURL(ps.url), ps.mom, nil); code != 404 || string(b) != `{"error":"not_uploaded","message":"the file of this photo is not on the server yet"}`+"\n" {
		t.Fatalf("before upload: %d %s", code, b)
	}

	// The upload; sending it again is fine.
	for i := 0; i < 2; i++ {
		if code, _, b := call(t, "PUT", fileURL(ps.url), ps.dad, jpeg, "Content-Type", "image/jpeg"); code != 204 || len(b) != 0 {
			t.Fatalf("upload %d: %d %s", i, code, b)
		}
	}
	got, err := os.ReadFile(filepath.Join(ps.dir, photoID+".jpg"))
	if err != nil || !bytes.Equal(got, jpeg) {
		t.Fatalf("file on disk: %v %q", err, got)
	}
	left, _ := filepath.Glob(filepath.Join(ps.dir, ".upload-*"))
	if len(left) != 0 {
		t.Fatalf("temporary files left: %v", left)
	}

	// Mom's phone learns that the file is there (a new server_seq).
	code, body = syncCall(t, ps.url, ps.mom, `{"since":3,"children":[],"events":[]}`)
	want = `{"cursor":4,"more":false,"children":[],"events":[],"contacts":[],"photos":[` +
		strings.TrimSuffix(photoJSON(sum(jpeg), len(jpeg), "s26", 1797969600000, ""), "}") + `,"uploaded":true,"server_seq":4}]}` + "\n"
	if code != 200 || body != want {
		t.Fatalf("mom's pull\n got %d %s\nwant 200 %s", code, body, want)
	}

	// And fetches it; the second time with the ETag she gets 304.
	code, hdr, b := call(t, "GET", fileURL(ps.url), ps.mom, nil)
	if code != 200 || !bytes.Equal(b, jpeg) {
		t.Fatalf("download: %d %q", code, b)
	}
	if got := fmt.Sprintf("%s|%s|%s|%s", hdr.Get("Content-Type"), hdr.Get("ETag"), hdr.Get("Cache-Control"), hdr.Get("Content-Length")); got != "image/jpeg|\""+sum(jpeg)+"\"|private, no-cache|22" {
		t.Fatalf("headers %s", got)
	}
	if code, _, b := call(t, "GET", fileURL(ps.url), ps.mom, nil, "If-None-Match", `"`+sum(jpeg)+`"`); code != 304 || len(b) != 0 {
		t.Fatalf("revalidate: %d %q", code, b)
	}

	// Deleting the photo removes the file and the endpoints answer 404.
	del := strings.Replace(photoJSON(sum(jpeg), len(jpeg), "s22", 1797969660000, ""), `"deleted":false`, `"deleted":true`, 1)
	if code, body := syncCall(t, ps.url, ps.mom, `{"since":4,"children":[],"events":[],"photos":[`+del+`]}`); code != 200 {
		t.Fatalf("delete %d %s", code, body)
	}
	if _, err := os.Stat(filepath.Join(ps.dir, photoID+".jpg")); !os.IsNotExist(err) {
		t.Fatalf("file still there: %v", err)
	}
	if code, _, b := call(t, "GET", fileURL(ps.url), ps.dad, nil); code != 404 || string(b) != `{"error":"not_found","message":"no such photo"}`+"\n" {
		t.Fatalf("after delete: %d %s", code, b)
	}
}

func TestPhotoNewFileReplacesTheOld(t *testing.T) {
	ps := newPhotoServer(t)
	syncCall(t, ps.url, ps.dad, `{"since":2,"children":[],"events":[],"photos":[`+photoJSON(sum(jpeg), len(jpeg), "s26", 1797969600000, "")+`]}`)
	if code, _, _ := call(t, "PUT", fileURL(ps.url), ps.dad, jpeg); code != 204 {
		t.Fatal(code)
	}
	cropped := append([]byte{0xFF, 0xD8, 0xFF, 0xDB}, []byte("cropped")...)
	code, body := syncCall(t, ps.url, ps.dad, `{"since":4,"children":[],"events":[],"photos":[`+photoJSON(sum(cropped), len(cropped), "s26", 1797969700000, `,"note":"crop"`)+`]}`)
	if code != 200 || !strings.Contains(body, `"uploaded":false`) {
		t.Fatalf("new version: %d %s", code, body)
	}
	if _, err := os.Stat(filepath.Join(ps.dir, photoID+".jpg")); !os.IsNotExist(err) {
		t.Fatalf("old file still there: %v", err)
	}
	// The old file no longer matches.
	if code, _, b := call(t, "PUT", fileURL(ps.url), ps.dad, jpeg); code != 422 || string(b) != `{"error":"invalid_field","field":"file","message":"must match the photo's size and sha256"}`+"\n" {
		t.Fatalf("old file: %d %s", code, b)
	}
	if code, _, _ := call(t, "PUT", fileURL(ps.url), ps.dad, cropped); code != 204 {
		t.Fatal(code)
	}
	if code, _, b := call(t, "GET", fileURL(ps.url), ps.mom, nil); code != 200 || !bytes.Equal(b, cropped) {
		t.Fatalf("download: %d %q", code, b)
	}
}

func TestPhotoFileRefused(t *testing.T) {
	ps := newPhotoServer(t)
	png := []byte("\x89PNG\r\n\x1a\nnot a jpeg")
	big := append(append([]byte{}, jpeg[:3]...), make([]byte, 8<<20)...)
	syncCall(t, ps.url, ps.dad, `{"since":2,"children":[],"events":[],"photos":[`+photoJSON(sum(png), len(png), "s26", 1797969600000, "")+`]}`)

	other := seedUserNamed(t, ps.st, "neighbour")
	cases := []struct {
		name, method, url, tok string
		body                   []byte
		code                   int
		want                   string
	}{
		{"no token", "PUT", fileURL(ps.url), "", jpeg, 401, `{"error":"unauthorized","message":"missing or unknown token"}`},
		{"not a jpeg", "PUT", fileURL(ps.url), ps.dad, png, 415, `{"error":"not_jpeg","message":"the file must be a JPEG"}`},
		{"wrong file", "PUT", fileURL(ps.url), ps.dad, jpeg, 422, `{"error":"invalid_field","field":"file","message":"must match the photo's size and sha256"}`},
		{"too big", "PUT", fileURL(ps.url), ps.dad, big, 413, `{"error":"too_large","message":"request body is larger than 8388608 bytes"}`},
		{"unknown photo", "PUT", ps.url + "/api/v1/photos/00000000-0000-4000-8000-000000000000/file", ps.dad, jpeg, 404, `{"error":"not_found","message":"no such photo"}`},
		{"not an id", "GET", ps.url + "/api/v1/photos/..%2F..%2Fbabylog.db/file", ps.dad, nil, 404, `{"error":"not_found","message":"no such photo"}`},
		{"other household", "GET", fileURL(ps.url), tokenFor(t, ps.st, other), nil, 404, `{"error":"not_found","message":"no such photo"}`},
		{"other household upload", "PUT", fileURL(ps.url), tokenFor(t, ps.st, other), png, 404, `{"error":"not_found","message":"no such photo"}`},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			code, _, b := call(t, c.method, c.url, c.tok, c.body)
			if code != c.code || string(b) != c.want+"\n" {
				t.Fatalf("got %d %s\nwant %d %s", code, b, c.code, c.want)
			}
		})
	}
	if entries, _ := os.ReadDir(ps.dir); len(entries) != 0 {
		t.Fatalf("files written: %v", entries)
	}
}

func TestPhotosOff(t *testing.T) {
	srv, st := newServerDeps(t)
	tok := tokenFor(t, st, seedUser(t, st))
	code, _, b := call(t, "GET", fileURL(srv.URL), tok, nil)
	if code != 503 || string(b) != `{"error":"photos_off","message":"this server keeps no photo files"}`+"\n" {
		t.Fatalf("got %d %s", code, b)
	}
}

func TestSyncRefusesBadPhoto(t *testing.T) {
	ps := newPhotoServer(t)
	bad := photoJSON("ABC", 1, "s26", 1797969600000, "")
	code, body := syncCall(t, ps.url, ps.dad, `{"since":0,"children":[],"events":[],"photos":[`+bad+`]}`)
	if code != 422 || body != `{"error":"invalid_field","field":"photos[0].sha256","message":"must be 64 lower-case hex digits"}`+"\n" {
		t.Fatalf("got %d %s", code, body)
	}
	orphan := strings.Replace(photoJSON(sum(jpeg), len(jpeg), "s26", 1797969600000, ""), "0b8a4c52", "aaaaaaaa", 1)
	code, body = syncCall(t, ps.url, ps.dad, `{"since":0,"children":[],"events":[],"photos":[`+orphan+`]}`)
	if code != 422 || body != `{"error":"invalid_field","field":"photos[0].event_id","message":"is not an event of this household"}`+"\n" {
		t.Fatalf("got %d %s", code, body)
	}
}

// seedUserNamed adds a user in a household of their own.
func seedUserNamed(t *testing.T, st *store.Store, login string) store.User {
	t.Helper()
	u, err := st.CreateHouseholdWithUser(context.Background(), login+"'s home",
		store.NewUser{Login: login, DisplayName: login, PasswordHash: "h"}, fixedNow())
	if err != nil {
		t.Fatal(err)
	}
	return u
}
