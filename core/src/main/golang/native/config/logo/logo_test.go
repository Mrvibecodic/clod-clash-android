package logo

import (
	"context"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"sync/atomic"
	"testing"
	"time"
)

func withOldLogo(t *testing.T) string {
	t.Helper()

	dir := t.TempDir()
	if err := os.WriteFile(filepath.Join(dir, "logo.png"), []byte("old"), 0600); err != nil {
		t.Fatal(err)
	}

	return dir
}

func files(t *testing.T, dir string) map[string]string {
	t.Helper()

	entries, err := os.ReadDir(dir)
	if err != nil {
		t.Fatal(err)
	}

	found := map[string]string{}

	for _, entry := range entries {
		content, _ := os.ReadFile(filepath.Join(dir, entry.Name()))
		found[entry.Name()] = string(content)
	}

	return found
}

func only(t *testing.T, dir, name, content string) {
	t.Helper()

	if found := files(t, dir); len(found) != 1 || found[name] != content {
		t.Errorf("folder holds %v, want only %s=%s", found, name, content)
	}
}

func serve(t *testing.T, handler http.HandlerFunc) string {
	t.Helper()

	server := httptest.NewServer(handler)
	t.Cleanup(server.Close)

	return server.URL
}

func jpeg(w http.ResponseWriter, _ *http.Request) {
	w.Header().Set("Content-Type", "image/jpeg; charset=binary")
	_, _ = w.Write([]byte("new"))
}

func TestNewLogoReplacesTheOldOne(t *testing.T) {
	dir := withOldLogo(t)

	if name := Fetch(context.Background(), dir, serve(t, jpeg), "agent", Timeout)(); name != "logo.jpg" {
		t.Errorf("name = %q", name)
	}

	only(t, dir, "logo.jpg", "new")
}

// Пока ответа нет, подписка идёт своим ходом, а в папке — прежний логотип
func TestFetchDoesNotWaitAndTouchesNothingUntilSaved(t *testing.T) {
	dir := withOldLogo(t)
	answer := make(chan struct{})

	save := Fetch(context.Background(), dir, serve(t, func(w http.ResponseWriter, r *http.Request) {
		<-answer
		jpeg(w, r)
	}), "agent", Timeout)

	only(t, dir, "logo.png", "old")
	close(answer)

	if name := save(); name != "logo.jpg" {
		t.Errorf("name = %q", name)
	}
}

func TestFailureKeepsTheOldLogo(t *testing.T) {
	for name, handler := range map[string]http.HandlerFunc{
		"refused":   func(w http.ResponseWriter, _ *http.Request) { w.WriteHeader(http.StatusNotFound) },
		"not image": func(w http.ResponseWriter, _ *http.Request) { _, _ = w.Write([]byte("<html>")) },
		"empty":     func(w http.ResponseWriter, _ *http.Request) { w.Header().Set("Content-Type", "image/png") },
		"too big": func(w http.ResponseWriter, _ *http.Request) {
			w.Header().Set("Content-Type", "image/png")
			_, _ = w.Write(make([]byte, maxBytes+1))
		},
	} {
		t.Run(name, func(t *testing.T) {
			dir := withOldLogo(t)

			if name := Fetch(context.Background(), dir, serve(t, handler), "agent", Timeout)(); name != "logo.png" {
				t.Errorf("name = %q", name)
			}

			only(t, dir, "logo.png", "old")
		})
	}
}

func TestSilentHostIsLeftAtTheLimit(t *testing.T) {
	dir := withOldLogo(t)
	hold := make(chan struct{})
	url := serve(t, func(http.ResponseWriter, *http.Request) { <-hold })

	t.Cleanup(func() { close(hold) })

	started := time.Now()

	if name := Fetch(context.Background(), dir, url, "agent", 200*time.Millisecond)(); name != "logo.png" {
		t.Errorf("name = %q", name)
	}

	if spent := time.Since(started); spent > 5*time.Second {
		t.Errorf("waited %s", spent)
	}
}

func TestNoTimeLeftKeepsTheOldLogoWithoutARequest(t *testing.T) {
	var asked atomic.Int32

	dir := withOldLogo(t)
	url := serve(t, func(w http.ResponseWriter, r *http.Request) {
		asked.Add(1)
		jpeg(w, r)
	})

	if name := Fetch(context.Background(), dir, url, "agent", 0)(); name != "logo.png" || asked.Load() != 0 {
		t.Errorf("name = %q, requests = %d", name, asked.Load())
	}
}

func TestLogoNoLongerSentIsRemoved(t *testing.T) {
	dir := withOldLogo(t)
	save := Fetch(context.Background(), dir, "", "agent", Timeout)

	only(t, dir, "logo.png", "old")

	if name := save(); name != "" || len(files(t, dir)) != 0 {
		t.Errorf("name = %q, folder = %v", name, files(t, dir))
	}
}

// Отказ устройству проверяет подписку до трёх раз — логотип качается один
func TestSavedOnce(t *testing.T) {
	var asked atomic.Int32

	dir := withOldLogo(t)
	save := Fetch(context.Background(), dir, serve(t, func(w http.ResponseWriter, r *http.Request) {
		asked.Add(1)
		jpeg(w, r)
	}), "agent", Timeout)

	if first, second := save(), save(); first != second || asked.Load() != 1 {
		t.Errorf("%q and %q, requests = %d", first, second, asked.Load())
	}
}
