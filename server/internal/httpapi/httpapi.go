// Package httpapi serves the REST API.
package httpapi

import (
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"log/slog"
	"net/http"
	"time"

	"github.com/vetalguru/babylog/server/internal/buildinfo"
	"github.com/vetalguru/babylog/server/internal/store"
	"github.com/vetalguru/babylog/server/web"
	"github.com/vetalguru/offline-sync/go/loginlimit"
)

type api struct {
	store    *store.Store
	now      func() time.Time
	log      *slog.Logger
	photoDir string
	limit    *loginlimit.Limiter
}

// Option changes how NewHandler serves.
type Option func(*api)

// WithPhotoDir keeps uploaded photo files in dir. Without it the photo file
// endpoints answer 503.
func WithPhotoDir(dir string) Option { return func(a *api) { a.photoDir = dir } }

// NewHandler returns the HTTP handler of the server. now is the clock, so
// tests can fix it.
func NewHandler(info buildinfo.Info, log *slog.Logger, st *store.Store, now func() time.Time, opts ...Option) http.Handler {
	a := &api{store: st, now: now, log: log, limit: loginlimit.New()}
	for _, o := range opts {
		o(a)
	}
	mux := http.NewServeMux()

	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, _ *http.Request) {
		w.Header().Set("Content-Type", "text/plain; charset=utf-8")
		_, _ = w.Write([]byte("ok\n"))
	})

	mux.HandleFunc("GET /api/version", func(w http.ResponseWriter, _ *http.Request) {
		a.writeJSON(w, http.StatusOK, info)
	})

	mux.HandleFunc("POST /api/v1/auth/login", a.login)
	mux.Handle("POST /api/v1/sync", a.requireUser(http.HandlerFunc(a.sync)))
	mux.Handle("PUT /api/v1/photos/{id}/file", a.requireUser(http.HandlerFunc(a.putPhotoFile)))
	mux.Handle("GET /api/v1/photos/{id}/file", a.requireUser(http.HandlerFunc(a.getPhotoFile)))

	// The web dashboard: its own paths only, so the API keeps its 404 and
	// 405 answers.
	page := web.Handler()
	for _, p := range web.Paths() {
		if p == "/" {
			p = "/{$}"
		}
		mux.Handle("GET "+p, page)
	}

	return securityHeaders(mux)
}

// apiError is the body of every error response.
type apiError struct {
	Error   string `json:"error"`
	Field   string `json:"field,omitempty"`
	Message string `json:"message,omitempty"`
}

func (a *api) writeJSON(w http.ResponseWriter, status int, v any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	if err := json.NewEncoder(w).Encode(v); err != nil {
		a.log.Error("write response", "err", err)
	}
}

func (a *api) fail(w http.ResponseWriter, status int, e apiError) {
	a.writeJSON(w, status, e)
}

// readJSON decodes exactly one JSON object of at most limit bytes into v,
// refusing unknown keys. It writes the error response itself and returns
// false when the body is not acceptable.
func (a *api) readJSON(w http.ResponseWriter, r *http.Request, limit int64, v any) bool {
	dec := json.NewDecoder(http.MaxBytesReader(w, r.Body, limit))
	dec.DisallowUnknownFields()
	err := dec.Decode(v)
	if err == nil {
		if dec.Decode(&struct{}{}) != io.EOF {
			a.fail(w, http.StatusBadRequest, apiError{Error: "bad_json", Message: "one JSON object expected"})
			return false
		}
		return true
	}
	var tooBig *http.MaxBytesError
	if errors.As(err, &tooBig) {
		a.fail(w, http.StatusRequestEntityTooLarge, apiError{Error: "too_large", Message: fmt.Sprintf("request body is larger than %d bytes", limit)})
		return false
	}
	a.fail(w, http.StatusBadRequest, apiError{Error: "bad_json", Message: err.Error()})
	return false
}

// securityHeaders adds the headers every response carries.
func securityHeaders(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		h := w.Header()
		h.Set("X-Content-Type-Options", "nosniff")
		h.Set("X-Frame-Options", "DENY")
		h.Set("Referrer-Policy", "no-referrer")
		next.ServeHTTP(w, r)
	})
}
