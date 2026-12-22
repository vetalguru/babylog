package web

import (
	"crypto/sha256"
	"encoding/hex"
	"io/fs"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
)

const wantCSP = "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self' data: blob:; " +
	"connect-src 'self'; manifest-src 'self'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'"

func get(t *testing.T, path string, hdr map[string]string) *httptest.ResponseRecorder {
	t.Helper()
	r := httptest.NewRequest(http.MethodGet, path, nil)
	for k, v := range hdr {
		r.Header.Set(k, v)
	}
	w := httptest.NewRecorder()
	Handler().ServeHTTP(w, r)
	return w
}

func etagOf(t *testing.T, name string) string {
	t.Helper()
	b, err := fs.ReadFile(files, "static/"+name)
	if err != nil {
		t.Fatal(err)
	}
	sum := sha256.Sum256(b)
	return `"` + hex.EncodeToString(sum[:])[:32] + `"`
}

func TestIndexAtRoot(t *testing.T) {
	w := get(t, "/", nil)
	if w.Code != 200 {
		t.Fatalf("status %d", w.Code)
	}
	h := w.Header()
	want := map[string]string{
		"Content-Type":            "text/html; charset=utf-8",
		"Content-Security-Policy": wantCSP,
		"Cache-Control":           "no-cache",
		"ETag":                    etagOf(t, "index.html"),
	}
	for k, v := range want {
		if got := h.Get(k); got != v {
			t.Errorf("%s = %q, want %q", k, got, v)
		}
	}
	if !strings.Contains(w.Body.String(), `<script type="module" src="js/app.js"></script>`) {
		t.Error("index.html does not load js/app.js as a module")
	}
}

func TestContentTypes(t *testing.T) {
	for path, ct := range map[string]string{
		"/js/app.js":            "text/javascript; charset=utf-8",
		"/js/model.js":          "text/javascript; charset=utf-8",
		"/js/i18n.js":           "text/javascript; charset=utf-8",
		"/css/app.css":          "text/css; charset=utf-8",
		"/icon.svg":             "image/svg+xml",
		"/icon-180.png":         "image/png",
		"/manifest.webmanifest": "application/manifest+json",
	} {
		w := get(t, path, nil)
		if w.Code != 200 || w.Header().Get("Content-Type") != ct {
			t.Errorf("%s: status %d, type %q; want 200, %q", path, w.Code, w.Header().Get("Content-Type"), ct)
		}
	}
}

func TestNotModified(t *testing.T) {
	w := get(t, "/js/app.js", map[string]string{"If-None-Match": etagOf(t, "js/app.js")})
	if w.Code != http.StatusNotModified || w.Body.Len() != 0 {
		t.Fatalf("status %d, body %d bytes; want 304, empty", w.Code, w.Body.Len())
	}
	w = get(t, "/js/app.js", map[string]string{"If-None-Match": `"other"`})
	if w.Code != 200 {
		t.Fatalf("stale etag: status %d, want 200", w.Code)
	}
}

func TestNotFound(t *testing.T) {
	for _, p := range []string{"/js/", "/js", "/index.html/", "/missing.js", "/../web.go", "/static/index.html", "/web.go"} {
		w := get(t, p, nil)
		if w.Code != 404 {
			t.Errorf("%s: status %d, want 404", p, w.Code)
		}
	}
}

func TestEveryFileIsServed(t *testing.T) {
	err := fs.WalkDir(files, "static", func(p string, d fs.DirEntry, err error) error {
		if err != nil || d.IsDir() {
			return err
		}
		name := strings.TrimPrefix(p, "static/")
		w := get(t, "/"+name, nil)
		if w.Code != 200 || w.Header().Get("Content-Type") == "" {
			t.Errorf("/%s: status %d, type %q", name, w.Code, w.Header().Get("Content-Type"))
		}
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}
}

func TestPaths(t *testing.T) {
	got := strings.Join(Paths(), " ")
	want := "/ /css/app.css /icon-180.png /icon.svg /index.html /js/api.js /js/app.js /js/i18n.js /js/look.js /js/model.js /manifest.webmanifest"
	if got != want {
		t.Fatalf("Paths = %q, want %q", got, want)
	}
}
