package dryrun

import (
	"crypto/ed25519"
	"crypto/rand"
	"crypto/x509"
	"encoding/pem"
	"os"
	"path/filepath"
	"reflect"
	"strings"
	"syscall"
	"testing"

	"github.com/metacubex/mihomo/config"
	C "github.com/metacubex/mihomo/constant"
	"github.com/metacubex/mihomo/hub/executor"
	"github.com/metacubex/mihomo/tunnel"
)

const live = `
mode: rule
ipv6: true
url-test-method: GET
url-test-url: https://example.com/live
url-test-status: 204
`

// Каждая общая настройка (кроме geodata-*) — не такая, как у живого конфига
const other = `
mode: direct
ipv6: false
unified-delay: true
tcp-concurrent: true
find-process-mode: always
inbound-tfo: true
inbound-mptcp: true
keep-alive-idle: 77
keep-alive-interval: 78
disable-keep-alive: true
url-test-method: HEAD
url-test-url: https://example.com/check
url-test-status: 200
interface-name: other0
routing-mark: 79
global-ua: other
etag-support: false
dns: {fake-ip-range6: 'fc00::1/64'}
proxies:
  - {name: node, type: ssh, server: 192.0.2.1, port: 22, username: user, private-key: key.pem}
rules:
  - MATCH,DIRECT
`

func applyLive(t *testing.T, content string) {
	t.Helper()

	C.SetHomeDir(t.TempDir())

	cfg, err := config.Parse([]byte(content))
	if err != nil {
		t.Fatal(err)
	}

	executor.ApplyConfig(cfg, true)
}

func unmarshal(t *testing.T, content string) *config.RawConfig {
	t.Helper()

	raw, err := config.UnmarshalRawConfig([]byte(content))
	if err != nil {
		t.Fatal(err)
	}

	return raw
}

// Разбор стоит на чтении ключа ssh-узла, пока выполняется at: ключ — канал, и
// ядро ждёт, когда в него напишут.
func parseWith(t *testing.T, key []byte, at func()) error {
	t.Helper()

	pipe := filepath.Join(C.Path.HomeDir(), "key.pem")
	if err := syscall.Mkfifo(pipe, 0600); err != nil {
		t.Fatal(err)
	}

	raw := unmarshal(t, other)
	done := make(chan error, 1)

	go func() {
		_, err := Parse(raw)
		done <- err
	}()

	opened := make(chan *os.File, 1)

	go func() {
		writer, _ := os.OpenFile(pipe, os.O_WRONLY, 0)
		opened <- writer
	}()

	select {
	case err := <-done:
		t.Fatalf("finished before the key was read: %v", err)
	case writer := <-opened:
		at()

		_, _ = writer.Write(key)
		_ = writer.Close()
	}

	return <-done
}

func sshKey(t *testing.T) []byte {
	t.Helper()

	_, private, err := ed25519.GenerateKey(rand.Reader)
	if err != nil {
		t.Fatal(err)
	}

	der, err := x509.MarshalPKCS8PrivateKey(private)
	if err != nil {
		t.Fatal(err)
	}

	return pem.EncodeToMemory(&pem.Block{Type: "PRIVATE KEY", Bytes: der})
}

func TestLiveSettingsStayWhileAnotherSubscriptionIsParsed(t *testing.T) {
	applyLive(t, live)

	before := executor.GetGeneral()

	err := parseWith(t, sshKey(t), func() {
		if now := executor.GetGeneral(); !reflect.DeepEqual(before, now) {
			t.Errorf("settings changed during the parse:\nwas %+v\nnow %+v", before, now)
		}
	})
	if err != nil {
		t.Fatal(err)
	}

	if now := executor.GetGeneral(); !reflect.DeepEqual(before, now) {
		t.Errorf("settings changed after the parse:\nwas %+v\nnow %+v", before, now)
	}
}

func TestModeSwitchedDuringTheParseStays(t *testing.T) {
	for name, key := range map[string][]byte{"accepted": sshKey(t), "rejected": []byte("not a key")} {
		t.Run(name, func(t *testing.T) {
			applyLive(t, live)

			err := parseWith(t, key, func() { SetMode(tunnel.Global) })

			if (err != nil) != (name == "rejected") {
				t.Fatalf("unexpected outcome: %v", err)
			}

			if mode := tunnel.Mode(); mode != tunnel.Global {
				t.Errorf("mode = %s, want global", mode)
			}
		})
	}
}

// Переключение до разбора разбор не повторяет: режим мог смениться и мимо SetMode
func TestEarlierSwitchIsNotRepeated(t *testing.T) {
	applyLive(t, live)
	SetMode(tunnel.Global)
	tunnel.SetMode(tunnel.Rule)

	if err := parseWith(t, sshKey(t), func() {}); err != nil {
		t.Fatal(err)
	}

	if mode := tunnel.Mode(); mode != tunnel.Rule {
		t.Errorf("mode = %s, want rule", mode)
	}
}

func TestSubscriptionIsNotEdited(t *testing.T) {
	applyLive(t, live)

	content := strings.Replace(other, "key.pem", "missing.pem", 1)
	raw := unmarshal(t, content)

	if _, err := Parse(raw); err == nil {
		t.Fatal("a missing key must be reported")
	}

	if want := unmarshal(t, content); !reflect.DeepEqual(raw, want) {
		t.Errorf("subscription edited:\nwant %+v\ngot  %+v", want, raw)
	}
}

// Чужой ipv6 живого конфига не меняет того, примет ли ядро подписку
func TestVerdictIsThatOfTheCore(t *testing.T) {
	t.Setenv("SKIP_SYSTEM_IPV6_CHECK", "true")

	for _, liveIPv6 := range []string{"true", "false"} {
		for _, ipv6 := range []string{"true", "false"} {
			for _, range4 := range []string{"198.18.0.1/16", "''"} {
				for _, range6 := range []string{"''", "fc00::1/64", "fc00::1/127", "192.0.2.0/24", "broken"} {
					content := "ipv6: " + ipv6 + "\ndns: {enable: true, enhanced-mode: fake-ip, nameserver: [192.0.2.1]" +
						", fake-ip-range: " + range4 + ", fake-ip-range6: '" + strings.Trim(range6, "'") + "'}\n"

					_, want := config.Parse([]byte(content))

					applyLive(t, strings.Replace(live, "ipv6: true", "ipv6: "+liveIPv6, 1))

					if _, got := Parse(unmarshal(t, content)); (got == nil) != (want == nil) {
						t.Errorf("live ipv6 %s, %s\nwant %v\ngot  %v", liveIPv6, content, want, got)
					}
				}
			}
		}
	}
}
