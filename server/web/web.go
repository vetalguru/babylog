// Package web serves the web dashboard: static files embedded in the
// binary, no build step, no third-party scripts.
package web

import (
	"bytes"
	"crypto/sha256"
	"embed"
	"encoding/hex"
	"io/fs"
	"net/http"
	"path"
	"strings"
	"time"
)

//go:embed static
var files embed.FS

// CSP allows only this server's own scripts, styles and API calls.
const CSP = "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self' data: blob:; " +
	"connect-src 'self'; manifest-src 'self'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'"

var types = map[string]string{
	".html":        "text/html; charset=utf-8",
	".js":          "text/javascript; charset=utf-8",
	".css":         "text/css; charset=utf-8",
	".svg":         "image/svg+xml",
	".png":         "image/png",
	".webmanifest": "application/manifest+json",
}

type file struct {
	body  []byte
	ctype string
	etag  string
}

// Paths lists the URL paths the dashboard serves: "/" and every file.
func Paths() []string {
	paths := []string{"/"}
	_ = fs.WalkDir(files, "static", func(p string, d fs.DirEntry, err error) error {
		if err == nil && !d.IsDir() {
			paths = append(paths, "/"+strings.TrimPrefix(p, "static/"))
		}
		return err
	})
	return paths
}

// Handler serves the dashboard: "/" is index.html, everything else is the
// file of that name, or 404. Browsers revalidate every file (no-cache), and
// an unchanged file costs a 304.
func Handler() http.Handler {
	byPath := map[string]file{}
	err := fs.WalkDir(files, "static", func(p string, d fs.DirEntry, err error) error {
		if err != nil || d.IsDir() {
			return err
		}
		b, err := fs.ReadFile(files, p)
		if err != nil {
			return err
		}
		ct, ok := types[path.Ext(p)]
		if !ok {
			panic("web: no content type for " + p)
		}
		sum := sha256.Sum256(b)
		byPath["/"+strings.TrimPrefix(p, "static/")] = file{b, ct, `"` + hex.EncodeToString(sum[:])[:32] + `"`}
		return nil
	})
	if err != nil {
		panic(err)
	}
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		p := r.URL.Path
		if p == "/" {
			p = "/index.html"
		}
		f, ok := byPath[p]
		h := w.Header()
		h.Set("Content-Security-Policy", CSP)
		if !ok {
			http.NotFound(w, r)
			return
		}
		h.Set("Content-Type", f.ctype)
		h.Set("Cache-Control", "no-cache")
		h.Set("ETag", f.etag)
		http.ServeContent(w, r, "", time.Time{}, bytes.NewReader(f.body))
	})
}
