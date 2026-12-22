// Package dryrun разбирает подписку, не применяя её: ради проверки скачанного
// или чтения узлов. Ядро на время разбора ставит себе общие настройки
// разбираемой подписки (режим, ipv6, unified-delay…), а туннель в это время
// работает на своей.
package dryrun

import (
	"sync"

	"github.com/metacubex/mihomo/config"
	"github.com/metacubex/mihomo/hub/executor"
	"github.com/metacubex/mihomo/tunnel"
)

var (
	modeLock     sync.Mutex
	modeSwitches uint64
	modeWanted   tunnel.TunnelMode
)

// SetMode переключает режим ядра. Переключение посреди Parse ядро откатило бы
// вместе с настройками разобранной подписки — Parse ставит его заново.
func SetMode(mode tunnel.TunnelMode) {
	modeLock.Lock()
	defer modeLock.Unlock()

	modeSwitches++
	modeWanted = mode

	tunnel.SetMode(mode)
}

// Parse — под замком смены конфига, пока ядро держит применённый: общие
// настройки остаются его, и живой трафик разбора не замечает (исключения — у
// keepGeneral). Общая часть итога поэтому не из raw — применять его нельзя.
func Parse(raw *config.RawConfig) (*config.Config, error) {
	modeLock.Lock()

	switches := modeSwitches
	kept := keepGeneral(*raw, executor.GetGeneral())

	modeLock.Unlock()

	defer func() {
		modeLock.Lock()
		defer modeLock.Unlock()

		if modeSwitches != switches {
			tunnel.SetMode(modeWanted)
		}
	}()

	return config.ParseRawConfig(&kept)
}

// Всё, что ядро ставит себе на время разбора (updateGeneral), кроме того, от чего
// зависит, примет ли оно саму подписку:
//   - geodata-* и geox-url. Из них живой трафик читает geodata-mode: правила GEOIP
//     на время разбора ищут в базе этого вида, а без её файла не срабатывают;
//   - ipv6, если у подписки есть fake-ip-range6: без ipv6 ядро его не проверяет.
func keepGeneral(raw config.RawConfig, live *config.General) config.RawConfig {
	if !raw.IPv6 {
		raw.DNS.FakeIPRange6 = ""
	}

	if raw.DNS.FakeIPRange6 == "" {
		raw.IPv6 = live.IPv6
	}

	raw.Mode = live.Mode
	raw.FindProcessMode = live.FindProcessMode
	raw.TCPConcurrent = live.TCPConcurrent
	raw.InboundTfo = live.InboundTfo
	raw.InboundMPTCP = live.InboundMPTCP
	raw.KeepAliveIdle = live.KeepAliveIdle
	raw.KeepAliveInterval = live.KeepAliveInterval
	raw.DisableKeepAlive = live.DisableKeepAlive
	raw.UnifiedDelay = live.UnifiedDelay
	raw.URLTestMethod = live.TestMethod
	raw.URLTestURL = live.TestURL
	raw.URLTestStatus = live.TestStatus
	raw.Interface = live.Interface
	raw.RoutingMark = live.RoutingMark
	raw.GlobalUA = live.GlobalUA
	raw.ETagSupport = live.ETagSupport

	return raw
}
